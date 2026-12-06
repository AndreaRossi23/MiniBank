package com.example.minibank.service.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * <b>DTO</b> (Data Transfer Object): il modello con cui lavora il service.
 * <p>
 * Ogni livello ha il suo modello:
 * <ul>
 *   <li>controller → {@code ClienteRequest} / {@code ClienteResponse} (il contratto HTTP)</li>
 *   <li>service → {@code ClienteDto} (la logica di business)</li>
 *   <li>repository → {@code ClienteEntity} (la tabella)</li>
 * </ul>
 * Così una modifica al database non cambia il JSON esposto ai client, e viceversa.
 */
public record ClienteDto(
        Long id,
        String nome,
        String cognome,
        String codiceFiscale,
        String email,
        LocalDate dataNascita,
        String citta,
        LocalDateTime dataRegistrazione
) {
}
