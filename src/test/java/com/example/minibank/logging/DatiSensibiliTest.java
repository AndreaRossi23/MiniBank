package com.example.minibank.logging;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DatiSensibiliTest {

    @Test
    void codiceFiscaleMostraSoloInizioEFine() {
        assertThat(DatiSensibili.codiceFiscale("RSSMRA90E14F205X")).isEqualTo("RSS*********205X");
    }

    @Test
    void emailMostraSoloLaPrimaLetteraEIlDominio() {
        assertThat(DatiSensibili.email("mario.rossi@example.com")).isEqualTo("m***@example.com");
    }

    @Test
    void valoriAssentiONonValidiNonRivelanoNulla() {
        assertThat(DatiSensibili.codiceFiscale(null)).isEqualTo("***");
        assertThat(DatiSensibili.codiceFiscale("ABC")).isEqualTo("***");
        assertThat(DatiSensibili.email("senza-chiocciola")).isEqualTo("***");
    }
}
