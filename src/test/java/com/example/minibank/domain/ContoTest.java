package com.example.minibank.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContoTest {

    private final Conto conto = new Conto(Iban.di("IT60X0542811101000000123456"), "Mario Rossi");

    @Test
    void accreditoEAddebitoAggiornanoSaldoEMovimenti() {
        conto.accredita(Importo.di("100"), "Stipendio");
        conto.addebita(Importo.di("30.50"), "Spesa");

        assertThat(conto.getSaldo()).isEqualTo(Importo.di("69.50"));
        assertThat(conto.getMovimenti())
                .extracting(Movimento::tipo)
                .containsExactly(TipoMovimento.ACCREDITO, TipoMovimento.ADDEBITO);
    }

    @Test
    void nonSiPuoAndareInRosso() {
        conto.accredita(Importo.di("10"), "Ricarica");

        assertThatThrownBy(() -> conto.addebita(Importo.di("10.01"), "Troppo"))
                .isInstanceOf(SaldoInsufficienteException.class);
        assertThat(conto.getSaldo()).isEqualTo(Importo.di("10")); // il saldo non è cambiato
    }

    @Test
    void imovimentiNonSiModificanoDallEsterno() {
        assertThatThrownBy(() -> conto.getMovimenti().clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
