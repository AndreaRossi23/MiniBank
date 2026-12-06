package com.example.minibank.controller.model;

import java.time.LocalDate;

/**
 * Modello della <b>response</b>: il JSON che MiniBank restituisce.
 * <p>
 * È separato dalla request perché contiene dati che il client non manda ma riceve:
 * l'{@code id} assegnato dalla banca, la data {@code clienteDal} e due campi calcolati
 * ({@code nominativo} ed {@code eta}) aggiunti nella lezione 03 con MapStruct.
 */
public record ClienteResponse(
        Long id,
        String nome,
        String cognome,
        String nominativo,
        String codiceFiscale,
        String email,
        LocalDate dataNascita,
        Integer eta,
        String citta,
        LocalDate clienteDal
) {
}
