package com.example.minibank.controller.model;

import com.example.minibank.domain.TipoProdotto;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.Map;

@Schema(description = "Nuovo prodotto del catalogo")
public record ProdottoRequest(
        @Schema(example = "CARTA-PLATINUM")
        @NotBlank(message = "il codice è obbligatorio")
        @Pattern(regexp = "[A-Z0-9-]{3,30}", message = "il codice: da 3 a 30 caratteri tra lettere maiuscole, cifre e '-'")
        String codice,

        @Schema(example = "Carta Platinum")
        @NotBlank(message = "il nome è obbligatorio")
        @Size(max = 100)
        String nome,

        @Schema(example = "CARTA")
        @NotNull(message = "il tipo è obbligatorio")
        TipoProdotto tipo,

        @Schema(example = "Carta di credito con plafond elevato e assicurazione viaggi")
        @Size(max = 500)
        String descrizione,

        @Schema(example = "12.50")
        @NotNull(message = "il canone mensile è obbligatorio (0 se gratuito)")
        @PositiveOrZero
        @Digits(integer = 6, fraction = 2)
        BigDecimal canoneMensile,

        @Schema(description = "Caratteristiche libere, diverse per ogni tipo di prodotto",
                example = "{\"circuito\": \"MASTERCARD\", \"plafondMensile\": 15000, \"assicurazioneViaggi\": true}")
        Map<String, Object> caratteristiche
) {
}
