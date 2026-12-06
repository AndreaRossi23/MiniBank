package com.example.minibank.domain;

import com.example.minibank.repository.model.ClienteEntity;
import com.example.minibank.repository.model.ContoEntity;
import com.example.minibank.repository.model.MovimentoEntity;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Le regole del conto della lezione 00, ora dentro l'entity: si testano ancora senza Spring né database.
 */
class ContoEntityTest {

    private final ContoEntity conto = new ContoEntity(Iban.di("IT60X0542811101000000123456"), new ClienteEntity());

    @Test
    void accreditoEAddebitoAggiornanoSaldoERestituisconoIlMovimento() {
        MovimentoEntity accredito = conto.accredita(Importo.di("100"), "Stipendio", "rif-1");
        MovimentoEntity addebito = conto.addebita(Importo.di("30.50"), "Spesa", "rif-2");

        assertThat(conto.getSaldo()).isEqualTo(Importo.di("69.50"));
        assertThat(accredito.getTipo()).isEqualTo(TipoMovimento.ACCREDITO);
        assertThat(addebito.getSaldoDopo()).isEqualTo(Importo.di("69.50"));
    }

    @Test
    void nonSiPuoAndareInRosso() {
        conto.accredita(Importo.di("10"), "Ricarica", "rif-1");

        assertThatThrownBy(() -> conto.addebita(Importo.di("10.01"), "Troppo", "rif-2"))
                .isInstanceOf(SaldoInsufficienteException.class);
        assertThat(conto.getSaldo()).isEqualTo(Importo.di("10")); // il saldo non è cambiato
    }

    @Test
    void unMovimentoDiImportoZeroNonEAmmesso() {
        assertThatThrownBy(() -> conto.accredita(Importo.ZERO, "Niente", "rif"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
