package com.example.minibank.client.antiriciclaggio;

import com.example.minibank.client.ServizioEsternoException;
import com.example.minibank.client.ServizioEsternoTemporaneoException;
import com.example.minibank.config.MiniBankProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.resilience.annotation.ConcurrencyLimit;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Client del <b>servizio antiriciclaggio</b> (AML/KYC), servizio esterno a MiniBank.
 * <p>
 * Contratto: {@code POST /api/v1/verifiche} con {@code {"codiceFiscale": "..."}} →
 * {@code {"esito": "CONSENTITO" | "SEGNALATO", "riferimento": "..."}}.
 * <p>
 * <b>Lezione 12 - un client robusto</b>. Un servizio esterno prima o poi sarà lento o irraggiungibile:
 * <ul>
 *   <li><b>Timeout</b> ({@code spring.http.clients.connect-timeout} / {@code read-timeout}): senza, un servizio
 *       bloccato terrebbe occupato un thread di Tomcat per sempre. Con abbastanza richieste, MiniBank si fermerebbe.</li>
 *   <li><b>Retry</b> ({@code @Retryable} di Spring Framework 7): solo sugli errori transitori, con attesa crescente
 *       (backoff esponenziale) e un po' di casualità (jitter), per non "martellare" un servizio già in difficoltà.</li>
 *   <li><b>Bulkhead</b> ({@code @ConcurrencyLimit}): al massimo N chiamate contemporanee verso questo servizio,
 *       così un servizio lento non consuma tutti i thread dell'applicazione.</li>
 * </ul>
 * Attenzione: si fa retry solo di operazioni <b>idempotenti</b> (ripeterle non cambia il risultato).
 * Una verifica lo è, un pagamento no.
 */
@Slf4j
@Component
public class AntiriciclaggioClient {

    private static final String SERVIZIO = "antiriciclaggio";

    private final RestClient restClient;

    /**
     * Il {@link RestClient.Builder} di Spring Boot ha già i timeout di {@code spring.http.clients.*}:
     * aggiungiamo solo l'indirizzo del servizio (configurazione tipizzata, lezione 08).
     */
    public AntiriciclaggioClient(RestClient.Builder builder, MiniBankProperties properties) {
        this.restClient = builder.baseUrl(properties.antiriciclaggio().baseUrl().toString()).build();
    }

    @Retryable(includes = ServizioEsternoTemporaneoException.class,
            maxRetriesString = "${minibank.resilienza.tentativi}",
            delayString = "${minibank.resilienza.attesa-ms}",
            multiplier = 2,
            jitter = 20)
    @ConcurrencyLimit(10)
    public VerificaResponse verifica(String codiceFiscale) {
        try {
            VerificaResponse risposta = restClient.post()
                    .uri("/api/v1/verifiche")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new VerificaRequest(codiceFiscale))
                    .retrieve()
                    .onStatus(HttpStatusCode::is5xxServerError, (request, response) -> {
                        throw new ServizioEsternoTemporaneoException(SERVIZIO);
                    })
                    .onStatus(HttpStatusCode::is4xxClientError, (request, response) -> {
                        throw new ServizioEsternoException(SERVIZIO);
                    })
                    .body(VerificaResponse.class);
            if (risposta == null || risposta.esito() == null) {
                throw new ServizioEsternoException(SERVIZIO);
            }
            return risposta;
        } catch (ResourceAccessException e) {
            // Timeout o servizio irraggiungibile: transitorio, si riprova
            log.warn("Servizio antiriciclaggio non raggiungibile: {}", e.getMessage());
            throw new ServizioEsternoTemporaneoException(SERVIZIO);
        } catch (RestClientException e) {
            log.error("Risposta non valida dal servizio antiriciclaggio", e);
            throw new ServizioEsternoException(SERVIZIO);
        }
    }
}
