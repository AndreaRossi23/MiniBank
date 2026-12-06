package com.example.minibank.domain;

/**
 * Eccezione di dominio: una regola del business è stata violata.
 * <p>
 * Estende {@link RuntimeException} (unchecked): chi chiama non è obbligato al try/catch.
 * Nella lezione 04 le eccezioni come questa diventeranno risposte HTTP chiare per il client.
 */
public class SaldoInsufficienteException extends RuntimeException {

    public SaldoInsufficienteException(Iban iban, Importo saldo, Importo richiesto) {
        super("Saldo insufficiente sul conto %s: disponibili %s, richiesti %s".formatted(iban, saldo, richiesto));
    }
}
