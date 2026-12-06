package com.example.minibank.exception;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Il formato <b>unico</b> di tutti gli errori di MiniBank. Qualunque cosa vada storto,
 * il client riceve sempre lo stesso JSON:
 * <pre>
 * {
 *   "timestamp": "2026-12-06T12:00:00+01:00",
 *   "status": 400,
 *   "error": "Bad Request",
 *   "code": "RICHIESTA_NON_VALIDA",
 *   "message": "La richiesta contiene dati non validi",
 *   "path": "/api/v1/clienti",
 *   "dettagli": [ { "campo": "email", "messaggio": "l'email non è valida" } ],
 *   "correlationId": "6f1c2a8e-3b7d-4c55-9a8e-1f2b3c4d5e6f"
 * }
 * </pre>
 * {@code @Builder} di Lombok genera un builder: con tanti campi è più leggibile di un costruttore.
 * {@code @JsonInclude(NON_EMPTY)}: "dettagli" compare solo se c'è qualcosa da dire.
 */
@Schema(description = "Formato unico degli errori di MiniBank")
@Builder
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ApiErrorResponse(
        OffsetDateTime timestamp,
        int status,
        String error,
        @Schema(description = "Codice stabile dell'errore, da usare nel codice del client", example = "CLIENTE_NON_TROVATO")
        String code,
        String message,
        String path,
        @Schema(description = "Campi non validi (solo per gli errori di validazione)")
        List<CampoNonValido> dettagli,
        @Schema(description = "Id della richiesta da comunicare all'assistenza: permette di trovare i log",
                example = "6f1c2a8e-3b7d-4c55-9a8e-1f2b3c4d5e6f")
        String correlationId
) {

    /** Un singolo campo che non ha superato la validazione. */
    public record CampoNonValido(String campo, String messaggio) {
    }
}
