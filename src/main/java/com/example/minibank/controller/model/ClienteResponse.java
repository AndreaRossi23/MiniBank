package com.example.minibank.controller.model;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;

/**
 * Modello della <b>response</b>: il JSON che MiniBank restituisce.
 * <p>
 * È separato dalla request perché contiene dati che il client non manda ma riceve:
 * l'{@code id} assegnato dalla banca, la data {@code clienteDal} e due campi calcolati
 * ({@code nominativo} ed {@code eta}) aggiunti nella lezione 03 con MapStruct.
 */
@Schema(description = "Cliente di MiniBank")
public record ClienteResponse(
        @Schema(description = "Identificativo assegnato da MiniBank", example = "1")
        Long id,
        @Schema(example = "Mario")
        String nome,
        @Schema(example = "Rossi")
        String cognome,
        @Schema(description = "Nome e cognome", example = "Mario Rossi")
        String nominativo,
        @Schema(example = "RSSMRA90E14F205X")
        String codiceFiscale,
        @Schema(example = "mario.rossi@example.com")
        String email,
        @Schema(example = "1990-05-14")
        LocalDate dataNascita,
        @Schema(description = "Età in anni compiuti", example = "36")
        Integer eta,
        @Schema(example = "Milano")
        String citta,
        @Schema(description = "Data di registrazione in MiniBank", example = "2026-12-06")
        LocalDate clienteDal
) {
}
