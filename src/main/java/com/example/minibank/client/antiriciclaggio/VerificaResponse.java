package com.example.minibank.client.antiriciclaggio;

/**
 * La risposta del servizio antiriciclaggio.
 *
 * @param esito       CONSENTITO se il cliente può essere registrato, SEGNALATO se compare nelle liste di controllo
 * @param riferimento identificativo della verifica, da conservare per gli audit
 */
public record VerificaResponse(Esito esito, String riferimento) {

    public enum Esito { CONSENTITO, SEGNALATO }

    public boolean isConsentito() {
        return esito == Esito.CONSENTITO;
    }
}
