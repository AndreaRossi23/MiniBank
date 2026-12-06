package com.example.minibank.exception;

import com.fasterxml.jackson.annotation.JsonInclude;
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
 *   "dettagli": [ { "campo": "email", "messaggio": "l'email non è valida" } ]
 * }
 * </pre>
 * {@code @Builder} di Lombok genera un builder: con tanti campi è più leggibile di un costruttore.
 * {@code @JsonInclude(NON_EMPTY)}: "dettagli" compare solo se c'è qualcosa da dire.
 */
@Builder
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ApiErrorResponse(
        OffsetDateTime timestamp,
        int status,
        String error,
        String code,
        String message,
        String path,
        List<CampoNonValido> dettagli
) {

    /** Un singolo campo che non ha superato la validazione. */
    public record CampoNonValido(String campo, String messaggio) {
    }
}
