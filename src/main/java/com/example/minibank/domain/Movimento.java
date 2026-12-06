package com.example.minibank.domain;

import java.time.LocalDateTime;

/**
 * Una riga dell'estratto conto. Un movimento registrato non cambia più: record immutabile.
 */
public record Movimento(TipoMovimento tipo, Importo importo, String causale, LocalDateTime dataOra) {
}
