package com.example.minibank.service;

import com.example.minibank.config.MiniBankProperties;
import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;
import com.example.minibank.domain.SaldoInsufficienteException;
import com.example.minibank.exception.ErrorCode;
import com.example.minibank.repository.ContoRepository;
import com.example.minibank.repository.MovimentoRepository;
import com.example.minibank.repository.model.ClienteEntity;
import com.example.minibank.repository.model.ContoEntity;
import com.example.minibank.service.dto.EsitoBonifico;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.net.URI;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BonificoServiceTest {

    private static final Iban IBAN_MARIO = Iban.italiano('X', "99999", "01600", "000000000001");
    private static final Iban IBAN_ANNA = Iban.italiano('X', "99999", "01600", "000000000002");

    @Mock
    private ContoRepository contoRepository;

    @Mock
    private MovimentoRepository movimentoRepository;

    private BonificoService bonificoService;
    private ContoEntity contoMario;
    private ContoEntity contoAnna;

    @BeforeEach
    void setUp() {
        MiniBankProperties properties = new MiniBankProperties(
                new MiniBankProperties.Banca("MiniBank", "99999", "01600"),
                new MiniBankProperties.Clienti(18),
                new MiniBankProperties.Bonifici(new BigDecimal("1000.00")),
                new MiniBankProperties.Antiriciclaggio(URI.create("http://localhost:1080")),
                new MiniBankProperties.Resilienza(2, 10),
                new MiniBankProperties.Jwt("non-usata-in-questo-test", "minibank", java.time.Duration.ofMinutes(15)),
                new MiniBankProperties.Sso("http://sso.test", URI.create("http://sso.test/certs"), "minibank-api"),
                new MiniBankProperties.Cors(java.util.List.of()));
        bonificoService = new BonificoService(contoRepository, movimentoRepository, properties);

        contoMario = new ContoEntity(IBAN_MARIO, cliente("Mario", "Rossi"));
        contoMario.accredita(Importo.di("500"), "Deposito", "rif-0");
        contoAnna = new ContoEntity(IBAN_ANNA, cliente("Anna", "Bianchi"));
    }

    private static ClienteEntity cliente(String nome, String cognome) {
        ClienteEntity cliente = new ClienteEntity();
        cliente.setNome(nome);
        cliente.setCognome(cognome);
        return cliente;
    }

    @Test
    void spostaIlDenaroESalvaDueMovimentiConLoStessoRiferimento() {
        when(contoRepository.findByIban(IBAN_MARIO)).thenReturn(Optional.of(contoMario));
        when(contoRepository.findByIban(IBAN_ANNA)).thenReturn(Optional.of(contoAnna));

        EsitoBonifico esito = bonificoService.esegui(IBAN_MARIO, IBAN_ANNA, Importo.di("120"), "Regalo");

        assertThat(contoMario.getSaldo()).isEqualTo(Importo.di("380"));
        assertThat(contoAnna.getSaldo()).isEqualTo(Importo.di("120"));
        assertThat(esito.saldoOrdinante()).isEqualTo(Importo.di("380"));
        verify(movimentoRepository, times(2)).save(any());
    }

    @Test
    void saldoInsufficienteNonSalvaNulla() {
        when(contoRepository.findByIban(IBAN_MARIO)).thenReturn(Optional.of(contoMario));
        when(contoRepository.findByIban(IBAN_ANNA)).thenReturn(Optional.of(contoAnna));

        assertThatThrownBy(() -> bonificoService.esegui(IBAN_MARIO, IBAN_ANNA, Importo.di("900"), "Troppo"))
                .isInstanceOf(SaldoInsufficienteException.class);
        verify(movimentoRepository, never()).save(any());
    }

    @Test
    void stessoContoVieneRifiutatoSenzaLeggereIlDatabase() {
        assertThatThrownBy(() -> bonificoService.esegui(IBAN_MARIO, IBAN_MARIO, Importo.di("10"), "Giroconto"))
                .extracting("errorCode").isEqualTo(ErrorCode.BONIFICO_STESSO_CONTO);
        verifyNoInteractions(contoRepository, movimentoRepository);
    }

    @Test
    void importoOltreIlMassimaleConfiguratoVieneRifiutato() {
        assertThatThrownBy(() -> bonificoService.esegui(IBAN_MARIO, IBAN_ANNA, Importo.di("1000.01"), "Auto"))
                .extracting("errorCode").isEqualTo(ErrorCode.IMPORTO_OLTRE_MASSIMALE);
        verifyNoInteractions(contoRepository);
    }

    @Test
    void contoBeneficiarioInesistente() {
        when(contoRepository.findByIban(IBAN_MARIO)).thenReturn(Optional.of(contoMario));
        when(contoRepository.findByIban(IBAN_ANNA)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bonificoService.esegui(IBAN_MARIO, IBAN_ANNA, Importo.di("10"), "Cena"))
                .extracting("errorCode").isEqualTo(ErrorCode.CONTO_NON_TROVATO);
        assertThat(contoMario.getSaldo()).isEqualTo(Importo.di("500"));
    }
}
