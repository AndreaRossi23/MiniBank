package com.example.minibank.service.dto;

import com.example.minibank.domain.TipoProdotto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

public record ProdottoDto(
        String codice,
        String nome,
        TipoProdotto tipo,
        String descrizione,
        BigDecimal canoneMensile,
        boolean attivo,
        Map<String, Object> caratteristiche,
        Instant dataModifica
) {
}
