package com.example.minibank.eventi;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * L'evento "è stato eseguito un bonifico" (lezione 20), pubblicato sul topic Kafka {@code minibank.bonifici}.
 * <p>
 * Dalla lezione 21 è l'evento <b>interno</b> dell'applicazione: su Kafka viaggia il contratto Avro
 * {@code eventi.avro.BonificoEseguito}, generato dallo schema (traduzione in {@link ContrattoEventi}).
 * <p>
 * Regole per un buon evento:
 * <ul>
 *   <li>nome al <b>passato</b>: racconta un fatto avvenuto, non chiede di fare qualcosa;</li>
 *   <li>è un <b>DTO</b>, mai un'entity JPA: è il contratto con altri servizi, che non conoscono il nostro database;</li>
 *   <li>ha un <b>id univoco</b>: chi lo riceve due volte (succede!) può riconoscerlo e ignorare il duplicato;</li>
 *   <li>contiene solo ciò che serve a chi lo consuma: niente causale (testo libero, può contenere dati personali).</li>
 * </ul>
 */
public record BonificoEseguitoEvento(
        String idEvento,
        String riferimento,
        String ibanOrdinante,
        String ibanBeneficiario,
        BigDecimal importo,
        Instant dataOra
) {
}
