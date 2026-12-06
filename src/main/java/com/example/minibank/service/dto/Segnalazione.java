package com.example.minibank.service.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Una segnalazione dell'antifrode, da verificare da parte di un operatore. */
public record Segnalazione(String riferimento, String ibanOrdinante, BigDecimal importo, String motivo,
                           LocalDateTime dataSegnalazione) {
}
