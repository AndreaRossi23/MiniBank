package com.example.minibank.client.cambi;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Risposta del servizio dei tassi di cambio: quante unità di {@code a} vale 1 unità di {@code da}. */
public record TassoCambio(String da, String a, BigDecimal tasso, LocalDate data) {
}
