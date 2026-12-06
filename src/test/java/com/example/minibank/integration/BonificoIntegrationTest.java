package com.example.minibank.integration;

import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;
import com.example.minibank.repository.ClienteRepository;
import com.example.minibank.repository.ContoRepository;
import com.example.minibank.repository.MovimentoRepository;
import com.example.minibank.repository.model.ClienteEntity;
import com.example.minibank.repository.model.MovimentoEntity;
import com.example.minibank.service.BonificoService;
import com.example.minibank.service.ContoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;

/**
 * Il bonifico con service, transazioni e database (H2) veri: verifichiamo l'<b>atomicità</b>.
 * <p>
 * {@code @MockitoSpyBean}: il repository dei movimenti è quello vero, ma "spiato". Possiamo farlo
 * fallire in un punto preciso (il salvataggio dell'accredito, cioè <i>dopo</i> l'addebito) e
 * controllare che il rollback abbia annullato tutto.
 */
@SpringBootTest
@ActiveProfiles("test")
class BonificoIntegrationTest {

    @Autowired
    private BonificoService bonificoService;

    @Autowired
    private ContoService contoService;

    @Autowired
    private ClienteRepository clienteRepository;

    @Autowired
    private ContoRepository contoRepository;

    @MockitoSpyBean
    private MovimentoRepository movimentoRepository;

    private Iban ordinante;
    private Iban beneficiario;

    @BeforeEach
    void apriDueConti() {
        movimentoRepository.deleteAll();
        contoRepository.deleteAll();
        clienteRepository.deleteAll();
        ordinante = contoService.apriConto(cliente("Mario", "RSSMRA80A01F205X").getId(), Importo.di("1000")).iban();
        beneficiario = contoService.apriConto(cliente("Anna", "BNCNNA85M41F205X").getId(), Importo.ZERO).iban();
    }

    private ClienteEntity cliente(String nome, String codiceFiscale) {
        ClienteEntity cliente = new ClienteEntity();
        cliente.setNome(nome);
        cliente.setCognome("Test");
        cliente.setCodiceFiscale(codiceFiscale);
        cliente.setEmail(nome.toLowerCase() + "@example.com");
        cliente.setDataNascita(LocalDate.of(1980, 1, 1));
        return clienteRepository.save(cliente);
    }

    private Importo saldo(Iban iban) {
        return contoService.trova(iban).saldo();
    }

    @Test
    void bonificoRiuscito() {
        bonificoService.esegui(ordinante, beneficiario, Importo.di("250"), "Affitto");

        assertThat(saldo(ordinante)).isEqualTo(Importo.di("750"));
        assertThat(saldo(beneficiario)).isEqualTo(Importo.di("250"));
    }

    @Test
    void seLAccreditoFallisceAncheLAddebitoVieneAnnullato() {
        // L'addebito va a buon fine, poi il salvataggio dell'accredito esplode
        doThrow(new IllegalStateException("database non disponibile"))
                .when(movimentoRepository)
                .save(argThat((MovimentoEntity m) -> m.getCausale().startsWith("Bonifico da")));

        assertThatThrownBy(() -> bonificoService.esegui(ordinante, beneficiario, Importo.di("250"), "Affitto"))
                .isInstanceOf(IllegalStateException.class);

        // Rollback: nessuno dei due saldi è cambiato
        assertThat(saldo(ordinante)).isEqualTo(Importo.di("1000"));
        assertThat(saldo(beneficiario)).isEqualTo(Importo.ZERO);
        assertThat(movimentoRepository.count()).isEqualTo(1); // solo il deposito iniziale
    }

    @Test
    void saldoInsufficienteNonLasciaTracce() {
        assertThatThrownBy(() -> bonificoService.esegui(ordinante, beneficiario, Importo.di("1000.01"), "Troppo"));

        assertThat(saldo(ordinante)).isEqualTo(Importo.di("1000"));
        assertThat(movimentoRepository.count()).isEqualTo(1);
    }
}
