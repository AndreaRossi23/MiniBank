package com.example.minibank.controller.model;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Schema(description = "Esito di un bonifico eseguito")
public record BonificoResponse(
        @Schema(description = "Riferimento univoco dell'operazione") String riferimento,
        @Schema(example = "IT60X9999901600000000000001") String ordinante,
        @Schema(example = "IT33X9999901600000000000002") String beneficiario,
        @Schema(example = "250.00") BigDecimal importo,
        @Schema(example = "Affitto dicembre") String causale,
        @Schema(description = "Saldo dell'ordinante dopo il bonifico", example = "750.00") BigDecimal saldoOrdinante,
        LocalDateTime dataOra
) {
}
