package com.example.minibank.controller.api;

import com.example.minibank.controller.model.BonificoRequest;
import com.example.minibank.controller.model.BonificoResponse;
import com.example.minibank.exception.ApiErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@Tag(name = "Bonifici", description = "Bonifici tra conti MiniBank")
public interface BonificoApi {

    @Operation(summary = "Esegue un bonifico",
            description = "Addebito e accredito avvengono in un'unica transazione: o entrambi, o nessuno.")
    @ApiResponse(responseCode = "201", description = "Bonifico eseguito")
    @ApiResponse(responseCode = "400", description = "Dati non validi (es. IBAN errato)",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Conto ordinante o beneficiario inesistente",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Il conto è stato modificato nello stesso momento: riprovare",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "422", description = "Saldo insufficiente, importo oltre il massimale o stesso conto",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @PostMapping("/api/v1/bonifici")
    ResponseEntity<BonificoResponse> esegui(@Valid @RequestBody BonificoRequest request);
}
