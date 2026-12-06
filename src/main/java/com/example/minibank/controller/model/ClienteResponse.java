package com.example.minibank.controller.model;

import java.time.LocalDate;

/**
 * Modello della <b>response</b>: il JSON che MiniBank restituisce.
 * <p>
 * È separato dalla request perché contiene dati che il client non manda ma riceve:
 * l'{@code id} assegnato dalla banca e la data {@code clienteDal}.
 */
public record ClienteResponse(
        Long id,
        String nome,
        String cognome,
        String codiceFiscale,
        String email,
        LocalDate dataNascita,
        String citta,
        LocalDate clienteDal
) {
}
