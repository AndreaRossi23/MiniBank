package com.example.minibank.controller.model;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** Informazioni pubbliche sulla banca e sull'ambiente in cui gira l'applicazione. */
@Schema(description = "Informazioni sulla banca")
public record BancaResponse(
        @Schema(example = "MiniBank") String nome,
        @Schema(example = "99999") String abi,
        @Schema(example = "01600") String cab,
        @Schema(description = "Età minima per diventare clienti", example = "18") int etaMinimaCliente,
        @Schema(description = "Profili Spring attivi", example = "[\"docker\"]") List<String> profiliAttivi
) {
}
