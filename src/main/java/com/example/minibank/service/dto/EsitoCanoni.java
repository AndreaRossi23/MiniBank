package com.example.minibank.service.dto;

import java.time.YearMonth;

/** Riepilogo di un giro di addebito dei canoni. */
public record EsitoCanoni(YearMonth mese, int addebitati, int giaAddebitati, int saldoInsufficiente) {
}
