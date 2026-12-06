package com.example.minibank.controller.model;

import com.example.minibank.validation.IbanValido;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

@Schema(description = "Ordine di bonifico tra conti MiniBank")
public record BonificoRequest(
        @Schema(example = "IT60X9999901600000000000001")
        @NotBlank(message = "l'IBAN dell'ordinante è obbligatorio")
        @IbanValido
        String ibanOrdinante,

        @Schema(example = "IT33X9999901600000000000002")
        @NotBlank(message = "l'IBAN del beneficiario è obbligatorio")
        @IbanValido
        String ibanBeneficiario,

        @Schema(example = "250.00")
        @NotNull(message = "l'importo è obbligatorio")
        @Positive(message = "l'importo deve essere maggiore di zero")
        @Digits(integer = 13, fraction = 2, message = "al massimo 2 decimali")
        BigDecimal importo,

        @Schema(example = "Affitto dicembre")
        @NotBlank(message = "la causale è obbligatoria")
        @Size(max = 140, message = "la causale può avere al massimo 140 caratteri")
        String causale
) {
}
