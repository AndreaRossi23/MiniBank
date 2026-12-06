package com.example.minibank.controller.model;

import com.example.minibank.domain.Ruolo;
import io.swagger.v3.oas.annotations.media.Schema;

/** L'utente collegato e, per i clienti, la sua anagrafica. */
@Schema(description = "Profilo dell'utente autenticato")
public record ProfiloResponse(
        @Schema(example = "lucia") String username,
        Ruolo ruolo,
        @Schema(description = "Anagrafica (solo per i clienti)") ClienteResponse cliente
) {
}
