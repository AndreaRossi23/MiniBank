package com.example.minibank.controller.model;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Schema(description = "Conto corrente")
public record ContoResponse(
        @Schema(example = "IT60X9999901600000000000001") String iban,
        @Schema(example = "1") Long clienteId,
        @Schema(example = "Mario Rossi") String intestatario,
        @Schema(example = "1250.00") BigDecimal saldo,
        @Schema(description = "Data di apertura (assente negli elenchi)") LocalDateTime dataApertura
) {
}
