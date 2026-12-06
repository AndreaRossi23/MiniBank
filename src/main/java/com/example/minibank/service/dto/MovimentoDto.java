package com.example.minibank.service.dto;

import com.example.minibank.domain.Importo;
import com.example.minibank.domain.TipoMovimento;

import java.time.LocalDateTime;

/** Una riga dell'estratto conto. */
public record MovimentoDto(
        TipoMovimento tipo,
        Importo importo,
        String causale,
        String riferimento,
        Importo saldoDopo,
        LocalDateTime dataOra
) {
}
