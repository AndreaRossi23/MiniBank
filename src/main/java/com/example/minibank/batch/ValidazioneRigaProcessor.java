package com.example.minibank.batch;

import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;
import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * <b>Processor</b> (lezione 19): trasforma ogni riga letta in un bonifico da eseguire, o la rifiuta.
 * <p>
 * Il processor lavora su un elemento alla volta e non deve avere effetti collaterali: valida e trasforma.
 * Se lancia {@link RigaNonValidaException} la riga viene scartata (lo step la dichiara "skippable").
 * Riusa le regole del dominio della lezione 00: {@code Iban.di} verifica formato e checksum.
 */
@Component
public class ValidazioneRigaProcessor implements ItemProcessor<RigaBonifico, BonificoDaEseguire> {

    @Override
    public BonificoDaEseguire process(RigaBonifico riga) {
        Iban ordinante = iban(riga.ibanOrdinante(), "ordinante");
        Iban beneficiario = iban(riga.ibanBeneficiario(), "beneficiario");
        Importo importo = importo(riga.importo());
        String causale = riga.causale() == null ? "" : riga.causale().trim();
        if (causale.isEmpty() || causale.length() > 140) {
            throw new RigaNonValidaException("causale mancante o più lunga di 140 caratteri");
        }
        return new BonificoDaEseguire(ordinante, beneficiario, importo, causale, riga);
    }

    private static Iban iban(String valore, String ruolo) {
        try {
            return Iban.di(valore == null ? "" : valore.trim());
        } catch (IllegalArgumentException e) {
            throw new RigaNonValidaException("IBAN " + ruolo + " non valido");
        }
    }

    private static Importo importo(String valore) {
        try {
            BigDecimal numero = new BigDecimal(valore.trim());
            if (numero.signum() <= 0 || numero.scale() > 2) {
                throw new RigaNonValidaException("importo deve essere positivo con al massimo 2 decimali");
            }
            return new Importo(numero);
        } catch (NumberFormatException | NullPointerException e) {
            throw new RigaNonValidaException("importo non numerico");
        }
    }
}
