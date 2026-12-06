package com.example.minibank.batch;

/**
 * Una riga del file CSV così come arriva, ancora da validare: tutto stringhe.
 * <pre>
 * ibanOrdinante;ibanBeneficiario;importo;causale
 * IT02X9999901600900000000003;IT56X9999901600900000000001;1500.00;Stipendio dicembre
 * </pre>
 */
public record RigaBonifico(String ibanOrdinante, String ibanBeneficiario, String importo, String causale) {

    /** Per il registro degli scarti: la riga come appariva nel file. */
    public String comeTesto() {
        return String.join(";", ibanOrdinante, ibanBeneficiario, importo, causale);
    }
}
