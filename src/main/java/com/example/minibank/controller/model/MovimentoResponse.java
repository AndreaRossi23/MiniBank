package com.example.minibank.controller.model;

import com.example.minibank.domain.TipoMovimento;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Schema(description = "Riga dell'estratto conto")
public record MovimentoResponse(
        TipoMovimento tipo,
        @Schema(example = "250.00") BigDecimal importo,
        @Schema(example = "Affitto dicembre") String causale,
        @Schema(description = "Riferimento dell'operazione (uguale per addebito e accredito di un bonifico)")
        String riferimento,
        @Schema(description = "Saldo del conto dopo il movimento", example = "750.00") BigDecimal saldoDopo,
        LocalDateTime dataOra
) {
}
