package com.example.minibank.controller;

import com.example.minibank.service.CanoneMensileService;
import com.example.minibank.service.dto.EsitoCanoni;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.YearMonth;

/**
 * Operazioni di back office lanciate a mano dagli operatori (lezione 18).
 * Lo stesso addebito dei canoni che il job esegue il primo del mese, ma su richiesta (es. per recuperare un mese).
 */
@Tag(name = "Operazioni", description = "Operazioni di back office (solo operatori)")
@RestController
@RequiredArgsConstructor
public class OperazioniController {

    private final CanoneMensileService canoneMensileService;

    @Operation(summary = "Addebita il canone mensile su tutti i conti",
            description = "Idempotente: rilanciato per lo stesso mese non addebita due volte.")
    @PostMapping("/api/v1/operazioni/canoni")
    public EsitoCanoni addebitaCanoni(
            @Parameter(description = "Mese, formato AAAA-MM", example = "2026-12") @RequestParam YearMonth mese) {
        return canoneMensileService.addebitaCanoni(mese);
    }
}
