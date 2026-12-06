package com.example.minibank.controller;

import com.example.minibank.domain.Iban;
import com.example.minibank.exception.ApiErrorResponse;
import com.example.minibank.service.EstrattoContoService;
import com.example.minibank.service.dto.StatoEstratto;
import com.example.minibank.validation.IbanValido;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;

/**
 * Estratti conto asincroni (lezione 18): richiesta → 202 Accepted → controllo dello stato → download del CSV.
 */
@Tag(name = "Estratti conto", description = "Estratto conto mensile in CSV, generato in background")
@RestController
@RequiredArgsConstructor
public class EstrattoContoController {

    private final EstrattoContoService estrattoContoService;

    @Operation(summary = "Richiede l'estratto conto di un mese",
            description = "Risponde subito 202: l'estratto si genera in background. L'header Location indica dove controllarne lo stato.")
    @ApiResponse(responseCode = "202", description = "Richiesta accettata")
    @ApiResponse(responseCode = "404", description = "Conto non trovato",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @PostMapping("/api/v1/conti/{iban}/estratti")
    @PreAuthorize("@autorizzazioni.puoAccedereAlConto(#iban, authentication)")
    public ResponseEntity<StatoEstratto> richiedi(
            @PathVariable @IbanValido String iban,
            @Parameter(description = "Mese, formato AAAA-MM", example = "2026-12") @RequestParam YearMonth mese) {
        StatoEstratto stato = estrattoContoService.richiedi(Iban.di(iban), mese);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/v1/estratti/{id}").buildAndExpand(stato.id()).toUri();
        return ResponseEntity.accepted().location(location).body(stato);
    }

    @Operation(summary = "Stato di una richiesta di estratto (IN_CORSO, PRONTO, ERRORE)")
    @GetMapping("/api/v1/estratti/{id}")
    @PreAuthorize("@autorizzazioni.puoAccedereAllEstratto(#id, authentication)")
    public StatoEstratto stato(@PathVariable String id) {
        return estrattoContoService.stato(id);
    }

    @Operation(summary = "Scarica l'estratto in CSV (solo quando è PRONTO)")
    @ApiResponse(responseCode = "409", description = "Estratto non ancora pronto",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @GetMapping(value = "/api/v1/estratti/{id}/csv", produces = "text/csv")
    @PreAuthorize("@autorizzazioni.puoAccedereAllEstratto(#id, authentication)")
    public ResponseEntity<byte[]> csv(@PathVariable String id) {
        StatoEstratto stato = estrattoContoService.stato(id);
        byte[] contenuto = estrattoContoService.csv(id).getBytes(StandardCharsets.UTF_8);
        String nomeFile = "estratto-" + stato.iban() + "-" + stato.mese() + ".csv";
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                // "attachment": il browser lo scarica come file invece di mostrarlo
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(nomeFile).build().toString())
                .body(contenuto);
    }
}
