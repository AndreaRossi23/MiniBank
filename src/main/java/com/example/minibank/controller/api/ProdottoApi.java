package com.example.minibank.controller.api;

import com.example.minibank.controller.model.ProdottoRequest;
import com.example.minibank.controller.model.ProdottoResponse;
import com.example.minibank.domain.TipoProdotto;
import com.example.minibank.exception.ApiErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.math.BigDecimal;
import java.util.List;

@Tag(name = "Catalogo prodotti", description = "Conti, carte, mutui e investimenti offerti da MiniBank (MongoDB)")
@RequestMapping("/api/v1/prodotti")
public interface ProdottoApi {

    @Operation(summary = "Catalogo dei prodotti attivi",
            description = "Filtri facoltativi: tipo di prodotto, oppure canone mensile massimo.")
    @GetMapping
    List<ProdottoResponse> catalogo(
            @Parameter(description = "Tipo di prodotto") @RequestParam(required = false) TipoProdotto tipo,
            @Parameter(description = "Canone mensile massimo", example = "5")
            @RequestParam(required = false) @PositiveOrZero BigDecimal canoneMassimo);

    @Operation(summary = "Carte di un circuito",
            description = "Esempio di query su un campo interno al documento: caratteristiche.circuito")
    @GetMapping("/carte")
    List<ProdottoResponse> carte(@Parameter(example = "VISA") @RequestParam String circuito);

    @Operation(summary = "Dettaglio di un prodotto (anche disattivato)")
    @ApiResponse(responseCode = "404", description = "Prodotto non trovato",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @GetMapping("/{codice}")
    ProdottoResponse trova(@Parameter(example = "CARTA-GOLD") @PathVariable String codice);

    @Operation(summary = "Aggiunge un prodotto al catalogo")
    @ApiResponse(responseCode = "201", description = "Prodotto creato")
    @ApiResponse(responseCode = "409", description = "Codice già usato",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @PostMapping
    ResponseEntity<ProdottoResponse> crea(@Valid @RequestBody ProdottoRequest request);

    @Operation(summary = "Disattiva un prodotto",
            description = "Non lo cancella: esce dal catalogo ma resta consultabile (soft delete).")
    @ApiResponse(responseCode = "204", description = "Prodotto disattivato")
    @ApiResponse(responseCode = "404", description = "Prodotto non trovato",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @DeleteMapping("/{codice}")
    ResponseEntity<Void> disattiva(@PathVariable String codice);
}
