package com.example.minibank.client.cambi;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

/**
 * Client <b>dichiarativo</b> del servizio esterno dei tassi di cambio (lezione 12).
 * <p>
 * Non c'è implementazione: si scrive solo l'interfaccia con le annotazioni {@code @HttpExchange}
 * e Spring genera il client a runtime (come Spring Data fa per i repository).
 * È l'alternativa nativa di Spring a OpenFeign. Indirizzo e timeout si configurano con le property
 * {@code spring.http.serviceclient.cambi.*} (vedi {@code HttpClientsConfig}).
 * <p>
 * Confronta con {@code AntiriciclaggioClient}: là il client è scritto a mano con {@code RestClient}.
 * Scritto a mano si controlla ogni dettaglio; dichiarativo si scrive molto meno codice.
 */
@HttpExchange("/api/v1/tassi")
public interface TassiCambioClient {

    /** GET /api/v1/tassi/{da}/{a} → {"da":"EUR","a":"USD","tasso":1.0842,"data":"2026-12-05"} */
    @GetExchange("/{da}/{a}")
    TassoCambio tasso(@PathVariable String da, @PathVariable String a);
}
