package com.example.minibank.integrazione;

/** L'esito di un singolo accredito del flusso (lezione 22). */
public record EsitoAccredito(String riferimento, Stato stato, String motivo) {

    public enum Stato { REGISTRATO, GIA_REGISTRATO, SCARTATO }

    public static EsitoAccredito registrato(String riferimento) {
        return new EsitoAccredito(riferimento, Stato.REGISTRATO, null);
    }

    public static EsitoAccredito giaRegistrato(String riferimento) {
        return new EsitoAccredito(riferimento, Stato.GIA_REGISTRATO, null);
    }

    public static EsitoAccredito scartato(String riferimento, String motivo) {
        return new EsitoAccredito(riferimento, Stato.SCARTATO, motivo);
    }
}
