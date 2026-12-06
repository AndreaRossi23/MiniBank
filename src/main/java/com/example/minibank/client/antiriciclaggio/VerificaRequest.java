package com.example.minibank.client.antiriciclaggio;

/** Il JSON che inviamo al servizio antiriciclaggio. */
public record VerificaRequest(String codiceFiscale) {
}
