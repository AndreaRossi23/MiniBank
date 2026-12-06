package com.example.minibank.client.antiriciclaggio;

import com.example.minibank.exception.ErrorCode;
import com.example.minibank.exception.MiniBankException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Client del <b>servizio antiriciclaggio</b> (AML/KYC): prima di aprire un rapporto, una banca deve verificare
 * che il cliente non compaia nelle liste di controllo. È un servizio <b>esterno</b> a MiniBank.
 * <p>
 * Contratto: {@code POST /api/v1/verifiche} con {@code {"codiceFiscale": "..."}} →
 * {@code {"esito": "CONSENTITO" | "SEGNALATO", "riferimento": "..."}}.
 * <p>
 * Il client isola il resto dell'applicazione dai dettagli HTTP: il service chiama un metodo Java
 * e riceve un record, oppure una {@link MiniBankException} se il servizio non risponde come previsto.
 * <p>
 * <b>Lezione 07:</b> versione essenziale, testata con MockServer.
 * <b>Lezione 12:</b> diventerà robusto (timeout, retry, circuit breaker).
 */
@Slf4j
@Component
public class AntiriciclaggioClient {

    private final RestClient restClient;

    /**
     * Spring Boot fornisce un {@link RestClient.Builder} già configurato (Jackson, ecc.):
     * lo personalizziamo con l'indirizzo del servizio, letto da {@code application.properties}.
     */
    public AntiriciclaggioClient(RestClient.Builder builder,
                                 @Value("${minibank.antiriciclaggio.base-url}") String baseUrl) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    public VerificaResponse verifica(String codiceFiscale) {
        try {
            VerificaResponse risposta = restClient.post()
                    .uri("/api/v1/verifiche")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new VerificaRequest(codiceFiscale))
                    .retrieve()
                    // Qualunque 4xx/5xx del servizio esterno è un problema "suo": lo trasformiamo in un nostro 503
                    .onStatus(HttpStatusCode::isError, (request, response) -> {
                        throw new MiniBankException(ErrorCode.SERVIZIO_ESTERNO_NON_DISPONIBILE, "antiriciclaggio");
                    })
                    .body(VerificaResponse.class);
            if (risposta == null || risposta.esito() == null) {
                throw new MiniBankException(ErrorCode.SERVIZIO_ESTERNO_NON_DISPONIBILE, "antiriciclaggio");
            }
            return risposta;
        } catch (MiniBankException e) {
            throw e;
        } catch (RestClientException e) {
            // Servizio spento, timeout, risposta illeggibile...
            log.error("Chiamata al servizio antiriciclaggio fallita", e);
            throw new MiniBankException(ErrorCode.SERVIZIO_ESTERNO_NON_DISPONIBILE, "antiriciclaggio");
        }
    }
}
