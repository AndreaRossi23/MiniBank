package com.example.minibank.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Ripasso Java attraverso il dominio di MiniBank: ogni test è un piccolo esempio eseguibile.
 * Lancialo dall'IDE (icona ▶) e modificalo per sperimentare. I test sono l'argomento della lezione 07.
 */
class ImportoTest {

    @Test
    void conDoubleISoldiSiPerdono_conBigDecimalNo() {
        assertThat(0.1 + 0.2).isNotEqualTo(0.3);                                 // 0.30000000000000004
        assertThat(Importo.di("0.10").piu(Importo.di("0.20"))).isEqualTo(Importo.di("0.30"));
    }

    @Test
    void normalizzaSempreADueDecimali() {
        assertThat(Importo.di("10").toString()).isEqualTo("10.00 EUR");
        assertThat(Importo.di("10.5")).isEqualTo(Importo.di("10.50")); // equals del record sui valori
    }

    @Test
    void unImportoNonPuoEssereNegativo() {
        assertThatThrownBy(() -> Importo.di("-1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Importo.di("10").meno(Importo.di("20")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void siPossonoConfrontare() {
        assertThat(Importo.di("100").isMaggioreDi(Importo.di("99.99"))).isTrue();
        assertThat(Importo.ZERO.isZero()).isTrue();
    }
}
