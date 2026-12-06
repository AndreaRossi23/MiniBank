package com.example.minibank.eventi;

import com.example.minibank.eventi.avro.BonificoEseguito;

import java.math.RoundingMode;
import java.time.temporal.ChronoUnit;

/**
 * Traduce tra l'evento <b>interno</b> ({@link BonificoEseguitoEvento}, un record nostro) e il <b>contratto</b> pubblicato
 * su Kafka ({@link BonificoEseguito}, classe generata dallo schema Avro {@code src/main/avro/BonificoEseguito.avsc}).
 * <p>
 * Perché due classi? Il contratto è condiviso con altri team e cambia solo con regole precise (compatibilità dello schema).
 * Il codice interno deve poter cambiare liberamente: la traduzione in un punto solo protegge entrambi.
 */
public final class ContrattoEventi {

    private ContrattoEventi() {
    }

    public static BonificoEseguito versoAvro(BonificoEseguitoEvento evento) {
        return BonificoEseguito.newBuilder()
                .setIdEvento(evento.idEvento())
                .setRiferimento(evento.riferimento())
                .setIbanOrdinante(evento.ibanOrdinante())
                .setIbanBeneficiario(evento.ibanBeneficiario())
                // Il tipo decimal di Avro pretende ESATTAMENTE la scala dello schema (2)
                .setImporto(evento.importo().setScale(2, RoundingMode.UNNECESSARY))
                // timestamp-millis: i microsecondi si perderebbero comunque, meglio dichiararlo
                .setDataOra(evento.dataOra().truncatedTo(ChronoUnit.MILLIS))
                .build();   // valuta non impostata: vale il default dello schema (EUR)
    }

    public static BonificoEseguitoEvento daAvro(BonificoEseguito avro) {
        return new BonificoEseguitoEvento(avro.getIdEvento(), avro.getRiferimento(), avro.getIbanOrdinante(),
                avro.getIbanBeneficiario(), avro.getImporto(), avro.getDataOra());
    }
}
