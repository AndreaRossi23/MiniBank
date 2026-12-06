package com.example.minibank.controller.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

@Schema(description = "Apertura di un nuovo conto")
public record AperturaContoRequest(
        @Schema(description = "Deposito iniziale (facoltativo)", example = "1000.00")
        @PositiveOrZero(message = "il deposito iniziale non può essere negativo")
        @Digits(integer = 13, fraction = 2, message = "al massimo 2 decimali")
        BigDecimal depositoIniziale
) {
}
