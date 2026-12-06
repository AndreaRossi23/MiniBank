package com.example.minibank.service.dto;

import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;

import java.time.LocalDateTime;

/** Il risultato di un bonifico eseguito. */
public record EsitoBonifico(
        String riferimento,
        Iban ordinante,
        Iban beneficiario,
        Importo importo,
        String causale,
        Importo saldoOrdinante,
        LocalDateTime dataOra
) {
}
