package com.example.minibank.service;

import com.example.minibank.domain.Conto;
import com.example.minibank.domain.Importo;
import com.example.minibank.domain.SaldoInsufficienteException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Avvia il contesto di Spring e si fa iniettare il service: se il test passa, Spring ha trovato
 * i bean (@Service, @Repository, @Component) e li ha collegati tra loro.
 * Il profilo "test" usa H2 e lascia spenta la demo in console.
 */
@SpringBootTest
@ActiveProfiles("test")
class ContoServiceTest {

    @Autowired
    private ContoService contoService;

    @Test
    void bonificoSpostaIlDenaroTraDueConti() {
        Conto mario = contoService.apriConto("Mario Rossi", Importo.di("500"));
        Conto anna = contoService.apriConto("Anna Bianchi", Importo.ZERO);

        contoService.bonifico(mario.getIban(), anna.getIban(), Importo.di("120"), "Regalo");

        assertThat(contoService.trova(mario.getIban()).getSaldo()).isEqualTo(Importo.di("380"));
        assertThat(contoService.trova(anna.getIban()).getSaldo()).isEqualTo(Importo.di("120"));
    }

    @Test
    void bonificoSenzaFondiVieneRifiutato() {
        Conto mario = contoService.apriConto("Mario Rossi", Importo.di("10"));
        Conto anna = contoService.apriConto("Anna Bianchi", Importo.ZERO);

        assertThatThrownBy(() -> contoService.bonifico(mario.getIban(), anna.getIban(), Importo.di("50"), "No"))
                .isInstanceOf(SaldoInsufficienteException.class);
        assertThat(contoService.trova(anna.getIban()).getSaldo()).isEqualTo(Importo.ZERO);
    }
}
