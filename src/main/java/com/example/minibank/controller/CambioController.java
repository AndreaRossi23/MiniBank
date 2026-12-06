package com.example.minibank.controller;

import com.example.minibank.exception.ApiErrorResponse;
import com.example.minibank.service.CambioValutaService;
import com.example.minibank.service.dto.Conversione;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

/**
 * Convertitore di valuta (lezione 12). Il {@link Conversione} del service è già la forma giusta
 * per la risposta: per un endpoint di sola lettura così semplice non serve un modello in più.
 */
@Tag(name = "Cambi", description = "Conversione di valuta tramite servizio esterno dei tassi di cambio")
@RestController
@RequiredArgsConstructor
public class CambioController {

    private final CambioValutaService cambioValutaService;

    @Operation(summary = "Converte un importo da una valuta a un'altra")
    @ApiResponse(responseCode = "200", description = "Conversione eseguita")
    @ApiResponse(responseCode = "422", description = "Cambio non disponibile per questa coppia di valute",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "503", description = "Servizio dei tassi non disponibile (dopo i tentativi)",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @GetMapping("/api/v1/cambi/conversione")
    public Conversione converti(
            @Parameter(example = "EUR") @RequestParam
            @Pattern(regexp = "[A-Z]{3}", message = "codice valuta ISO 4217 di 3 lettere (es. EUR)") String da,
            @Parameter(example = "USD") @RequestParam
            @Pattern(regexp = "[A-Z]{3}", message = "codice valuta ISO 4217 di 3 lettere (es. USD)") String a,
            @Parameter(example = "100.00") @RequestParam
            @Positive(message = "l'importo deve essere maggiore di zero")
            @Digits(integer = 13, fraction = 2, message = "al massimo 2 decimali") BigDecimal importo) {
        return cambioValutaService.converti(da, a, importo);
    }
}
