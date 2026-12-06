package com.example.minibank.controller;

import com.example.minibank.exception.ApiErrorResponse;
import com.example.minibank.service.BonificiMassiviService;
import com.example.minibank.service.dto.EsitoBonificiMassivi;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Bonifici massivi da file (lezione 19). Il cliente aziendale consegna il file in filiale,
 * l'operatore lo carica: il job parte in background e si controlla lo stato con l'id dell'esecuzione.
 */
@Tag(name = "Operazioni", description = "Operazioni di back office (solo operatori)")
@RestController
@RequiredArgsConstructor
public class BonificiMassiviController {

    private final BonificiMassiviService bonificiMassiviService;

    @Operation(summary = "Carica un file CSV di bonifici e avvia il job",
            description = "Colonne separate da ';': ibanOrdinante;ibanBeneficiario;importo;causale (con riga di intestazione).")
    @ApiResponse(responseCode = "202", description = "Job avviato: l'header Location indica dove controllarne lo stato")
    @ApiResponse(responseCode = "409", description = "Lo stesso file è già stato elaborato (o è in elaborazione)",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @PostMapping(value = "/api/v1/operazioni/bonifici-massivi", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<EsitoBonificiMassivi> carica(@RequestParam("file") MultipartFile file) {
        EsitoBonificiMassivi esito = bonificiMassiviService.avvia(file);
        return ResponseEntity.accepted()
                .location(ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}")
                        .buildAndExpand(esito.idEsecuzione()).toUri())
                .body(esito);
    }

    @Operation(summary = "Stato di un'esecuzione: righe lette, bonifici eseguiti, scarti con il motivo")
    @GetMapping("/api/v1/operazioni/bonifici-massivi/{idEsecuzione}")
    public EsitoBonificiMassivi stato(@PathVariable long idEsecuzione) {
        return bonificiMassiviService.stato(idEsecuzione);
    }
}
