package com.example.minibank.service.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Risultato di una conversione di valuta. */
public record Conversione(
        String da,
        String a,
        BigDecimal importo,
        BigDecimal tasso,
        BigDecimal importoConvertito,
        LocalDate dataTasso
) {
}
