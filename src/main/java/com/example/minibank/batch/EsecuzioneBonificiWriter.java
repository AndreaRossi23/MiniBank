package com.example.minibank.batch;

import com.example.minibank.service.BonificoService;
import lombok.RequiredArgsConstructor;
import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.stereotype.Component;

/**
 * <b>Writer</b> (lezione 19): esegue i bonifici di un <i>chunk</i> con lo stesso {@link BonificoService} delle API (lezione 09).
 * <p>
 * Il writer riceve un blocco di elementi (es. 10) dentro <b>una transazione</b>: o vengono salvati tutti, o nessuno.
 * Se un bonifico fallisce (saldo insufficiente, conto inesistente), Spring Batch annulla il chunk e lo rielabora
 * <b>un elemento alla volta</b> ("scan"), così da scartare solo quello sbagliato ed eseguire gli altri.
 * Il servizio del bonifico partecipa alla transazione del chunk (propagazione REQUIRED).
 */
@Component
@RequiredArgsConstructor
public class EsecuzioneBonificiWriter implements ItemWriter<BonificoDaEseguire> {

    private final BonificoService bonificoService;

    @Override
    public void write(Chunk<? extends BonificoDaEseguire> chunk) {
        for (BonificoDaEseguire bonifico : chunk) {
            bonificoService.esegui(bonifico.ordinante(), bonifico.beneficiario(), bonifico.importo(), bonifico.causale());
        }
    }
}
