package com.example.minibank.logging;

/**
 * Mascheramento dei dati personali prima di scriverli nei log.
 * <p>
 * I log vengono copiati, inviati a sistemi esterni, letti da molte persone e conservati a lungo:
 * per il GDPR (e per le policy di ogni banca) un codice fiscale o un'email in chiaro nei log sono un problema.
 * Si logga quanto basta per riconoscere il dato durante un'analisi, non il dato intero.
 */
public final class DatiSensibili {

    private DatiSensibili() {
        // classe di utilità: solo metodi statici, non si istanzia
    }

    /** {@code RSSMRA90E14F205X} → {@code RSS*********205X} */
    public static String codiceFiscale(String codiceFiscale) {
        if (codiceFiscale == null || codiceFiscale.length() < 8) {
            return "***";
        }
        return codiceFiscale.substring(0, 3)
                + "*".repeat(codiceFiscale.length() - 7)
                + codiceFiscale.substring(codiceFiscale.length() - 4);
    }

    /** {@code mario.rossi@example.com} → {@code m***@example.com} */
    public static String email(String email) {
        if (email == null || !email.contains("@")) {
            return "***";
        }
        int chiocciola = email.indexOf('@');
        return email.charAt(0) + "***" + email.substring(chiocciola);
    }
}
