package com.example.minibank.controller.model;

import com.example.minibank.domain.TipoProdotto;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

@Schema(description = "Prodotto del catalogo MiniBank")
public record ProdottoResponse(
        @Schema(example = "CARTA-GOLD") String codice,
        @Schema(example = "Carta Gold") String nome,
        TipoProdotto tipo,
        String descrizione,
        @Schema(example = "5.00") BigDecimal canoneMensile,
        boolean attivo,
        Map<String, Object> caratteristiche,
        Instant dataModifica
) {
}
