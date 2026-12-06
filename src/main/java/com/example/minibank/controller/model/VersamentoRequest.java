package com.example.minibank.controller.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

@Schema(description = "Versamento su un conto")
public record VersamentoRequest(
        @Schema(example = "100.00")
        @NotNull(message = "l'importo è obbligatorio")
        @Positive(message = "l'importo deve essere maggiore di zero")
        @Digits(integer = 13, fraction = 2, message = "al massimo 2 decimali")
        BigDecimal importo,

        @Schema(example = "Versamento contanti")
        @NotBlank(message = "la causale è obbligatoria")
        @Size(max = 140, message = "la causale può avere al massimo 140 caratteri")
        String causale
) {
}
