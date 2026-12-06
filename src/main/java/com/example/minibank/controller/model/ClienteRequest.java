package com.example.minibank.controller.model;

import java.time.LocalDate;

/**
 * Modello della <b>request</b>: il JSON che MiniBank accetta per registrare un cliente.
 * <p>
 * Jackson converte il body JSON in questo record (deserializzazione); le date arrivano
 * in formato ISO {@code "1990-05-14"}:
 * <pre>
 * { "nome": "Mario", "cognome": "Rossi", "codiceFiscale": "RSSMRA90E14F205X",
 *   "email": "mario.rossi@example.com", "dataNascita": "1990-05-14", "citta": "Milano" }
 * </pre>
 * La validazione dei campi (obbligatori, formato del codice fiscale, ...) arriva nella lezione 04.
 */
public record ClienteRequest(
        String nome,
        String cognome,
        String codiceFiscale,
        String email,
        LocalDate dataNascita,
        String citta
) {
}
