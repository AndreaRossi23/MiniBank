package com.example.minibank.integration;

import com.example.minibank.repository.ClienteRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockserver.integration.ClientAndServer;
import org.mockserver.model.JsonBody;
import org.mockserver.verify.VerificationTimes;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockserver.model.HttpRequest.request;
import static org.mockserver.model.HttpResponse.response;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <b>Test di integrazione</b>: tutta l'applicazione Spring (controller → service → repository su H2)
 * più un servizio esterno simulato da <b>MockServer</b>.
 * <p>
 * MockServer è un vero server HTTP avviato dal test su una porta libera: il nostro
 * {@code AntiriciclaggioClient} lo chiama via rete senza sapere che è finto. Così testiamo
 * anche ciò che un mock Mockito non vede: URL, JSON inviato, gestione degli status HTTP del servizio.
 * <p>
 * {@code @DynamicPropertySource} imposta l'indirizzo del servizio prima che Spring parta.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@Sql("/pulizia-database.sql") // lezione 10: tabelle vuote prima di ogni test, nel rispetto delle foreign key
class RegistrazioneClienteIntegrationTest {

    private static final ClientAndServer servizioAntiriciclaggio = ClientAndServer.startClientAndServer(0);

    @DynamicPropertySource
    static void indirizzoServizioEsterno(DynamicPropertyRegistry registry) {
        registry.add("minibank.antiriciclaggio.base-url",
                () -> "http://localhost:" + servizioAntiriciclaggio.getLocalPort());
    }

    @AfterAll
    static void fermaMockServer() {
        servizioAntiriciclaggio.stop();
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ClienteRepository clienteRepository;

    @BeforeEach
    void pulisci() {
        servizioAntiriciclaggio.reset();   // via le aspettative del test precedente
    }

    private void rispondeIlServizio(int status, String body) {
        servizioAntiriciclaggio
                .when(request().withMethod("POST").withPath("/api/v1/verifiche"))
                .respond(response().withStatusCode(status)
                        .withHeader("Content-Type", "application/json")
                        .withBody(body));
    }

    private String clienteJson(String codiceFiscale) {
        return """
                {
                  "nome": "Mario", "cognome": "Rossi", "codiceFiscale": "%s",
                  "email": "%s@example.com", "dataNascita": "1990-05-14"
                }""".formatted(codiceFiscale, codiceFiscale.toLowerCase());
    }

    @Test
    void clienteConsentitoVieneRegistratoESalvato() throws Exception {
        rispondeIlServizio(200, """
                { "esito": "CONSENTITO", "riferimento": "AML-TEST-1" }""");

        mockMvc.perform(post("/api/v1/clienti").contentType(MediaType.APPLICATION_JSON)
                        .content(clienteJson("RSSMRA90E14F205X")))
                .andExpect(status().isCreated());

        assertThat(clienteRepository.findByCodiceFiscale("RSSMRA90E14F205X")).isPresent();
        // Il servizio esterno ha ricevuto esattamente una richiesta, con il JSON atteso
        servizioAntiriciclaggio.verify(
                request().withMethod("POST").withPath("/api/v1/verifiche")
                        .withBody(JsonBody.json("""
                                { "codiceFiscale": "RSSMRA90E14F205X" }""")),
                VerificationTimes.exactly(1));
    }

    @Test
    void clienteSegnalatoNonVieneRegistrato() throws Exception {
        rispondeIlServizio(200, """
                { "esito": "SEGNALATO", "riferimento": "AML-TEST-2" }""");

        mockMvc.perform(post("/api/v1/clienti").contentType(MediaType.APPLICATION_JSON)
                        .content(clienteJson("SGNMRA90E14F205X")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("CLIENTE_NON_AMMISSIBILE"));

        assertThat(clienteRepository.count()).isZero();
    }

    @Test
    void servizioEsternoInErroreDa503() throws Exception {
        rispondeIlServizio(500, "{}");

        mockMvc.perform(post("/api/v1/clienti").contentType(MediaType.APPLICATION_JSON)
                        .content(clienteJson("ERRMRA90E14F205X")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVIZIO_ESTERNO_NON_DISPONIBILE"));

        assertThat(clienteRepository.count()).isZero();
    }

    @Test
    void servizioEsternoSpentoDa503() throws Exception {
        // Nessuna aspettativa: MockServer risponde 404 a qualunque richiesta → per noi è "non disponibile"
        mockMvc.perform(post("/api/v1/clienti").contentType(MediaType.APPLICATION_JSON)
                        .content(clienteJson("RSSMRA90E14F205X")))
                .andExpect(status().isServiceUnavailable());
    }
}
