package com.example.minibank.service.dto;

import java.time.LocalDateTime;

/** Lo stato di una richiesta di estratto conto. */
public record StatoEstratto(
        String id,
        String iban,
        String mese,
        String stato,
        String errore,
        LocalDateTime dataRichiesta,
        LocalDateTime dataCompletamento
) {
}
