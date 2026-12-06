package com.example.minibank.integration;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockserver.integration.ClientAndServer;
import org.mockserver.matchers.Times;
import org.mockserver.model.HttpRequest;
import org.mockserver.verify.VerificationTimes;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.concurrent.TimeUnit;

import static org.mockserver.model.HttpRequest.request;
import static org.mockserver.model.HttpResponse.response;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Il client dichiarativo dei tassi di cambio contro un MockServer: risposte normali, valuta non
 * supportata, servizio lento (timeout) e guasto temporaneo (retry che recupera).
 * <p>
 * Nel profilo test: read-timeout 500 ms, 2 nuovi tentativi con attesa di 10 ms (application-test.yml).
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class CambioValutaIntegrationTest {

    private static final ClientAndServer servizioTassi = ClientAndServer.startClientAndServer(0);

    @DynamicPropertySource
    static void indirizzoServizioTassi(DynamicPropertyRegistry registry) {
        registry.add("spring.http.serviceclient.cambi.base-url",
                () -> "http://localhost:" + servizioTassi.getLocalPort());
    }

    @AfterAll
    static void ferma() {
        servizioTassi.stop();
    }

    @Autowired
    private MockMvc mockMvc;

    @BeforeEach
    void reset() {
        servizioTassi.reset();
    }

    private static HttpRequest tassoEurUsd() {
        return request().withMethod("GET").withPath("/api/v1/tassi/EUR/USD");
    }

    private static String rispostaEurUsd() {
        return """
                { "da": "EUR", "a": "USD", "tasso": 1.0842, "data": "2026-12-05" }""";
    }

    @Test
    void convertePerIlTassoDelServizio() throws Exception {
        servizioTassi.when(tassoEurUsd())
                .respond(response().withHeader("Content-Type", "application/json").withBody(rispostaEurUsd()));

        mockMvc.perform(get("/api/v1/cambi/conversione").param("da", "EUR").param("a", "USD").param("importo", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tasso").value(1.0842))
                .andExpect(jsonPath("$.importoConvertito").value(108.42))
                .andExpect(jsonPath("$.dataTasso").value("2026-12-05"));
    }

    @Test
    void coppiaNonSupportataDa422SenzaRiprovare() throws Exception {
        // Nessuna aspettativa: MockServer risponde 404
        mockMvc.perform(get("/api/v1/cambi/conversione").param("da", "EUR").param("a", "XYZ").param("importo", "10"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("VALUTA_NON_SUPPORTATA"));

        // Un 404 è una risposta definitiva: una sola chiamata
        servizioTassi.verify(request().withPath("/api/v1/tassi/EUR/XYZ"), VerificationTimes.exactly(1));
    }

    @Test
    void unGuastoTemporaneoVieneSuperatoDalRetry() throws Exception {
        // La prima chiamata fallisce con 503, dalla seconda il servizio risponde
        servizioTassi.when(tassoEurUsd(), Times.once()).respond(response().withStatusCode(503));
        servizioTassi.when(tassoEurUsd())
                .respond(response().withHeader("Content-Type", "application/json").withBody(rispostaEurUsd()));

        mockMvc.perform(get("/api/v1/cambi/conversione").param("da", "EUR").param("a", "USD").param("importo", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importoConvertito").value(108.42));

        servizioTassi.verify(tassoEurUsd(), VerificationTimes.exactly(2));
    }

    @Test
    void unServizioLentoVaInTimeoutERispondiamo503() throws Exception {
        servizioTassi.when(tassoEurUsd())
                .respond(response().withHeader("Content-Type", "application/json").withBody(rispostaEurUsd())
                        .withDelay(TimeUnit.SECONDS, 3));   // read-timeout dei test: 500 ms

        mockMvc.perform(get("/api/v1/cambi/conversione").param("da", "EUR").param("a", "USD").param("importo", "100"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVIZIO_ESTERNO_NON_DISPONIBILE"));

        // 1 chiamata + 2 nuovi tentativi
        servizioTassi.verify(tassoEurUsd(), VerificationTimes.exactly(3));
    }

    @Test
    void stessaValutaEParametriNonValidi() throws Exception {
        mockMvc.perform(get("/api/v1/cambi/conversione").param("da", "EUR").param("a", "EUR").param("importo", "1"))
                .andExpect(status().isUnprocessableContent());
        mockMvc.perform(get("/api/v1/cambi/conversione").param("da", "euro").param("a", "USD").param("importo", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.dettagli.length()").value(2));
    }
}
