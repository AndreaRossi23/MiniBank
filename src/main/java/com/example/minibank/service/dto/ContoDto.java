package com.example.minibank.service.dto;

import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;

import java.time.LocalDateTime;

/** Un conto, come lo vede il livello service. */
public record ContoDto(
        Iban iban,
        Long clienteId,
        String intestatario,
        Importo saldo,
        LocalDateTime dataApertura
) {
}
