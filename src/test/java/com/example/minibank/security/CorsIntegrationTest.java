package com.example.minibank.security;

import com.example.minibank.support.TestDiIntegrazione;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CORS (lezione 17): simuliamo ciò che fa il browser quando l'app Angular su localhost:4200 chiama le API.
 */
@TestDiIntegrazione
class CorsIntegrationTest {

    private static final String FRONTEND = "http://localhost:4200";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void preflightDalFrontendAutorizzatoSenzaToken() throws Exception {
        // Il browser chiede il permesso PRIMA della chiamata vera, senza Authorization: non deve ricevere 401
        mockMvc.perform(options("/api/v1/me/conti")
                        .header("Origin", FRONTEND)
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", FRONTEND))
                .andExpect(header().string("Access-Control-Allow-Methods", containsString("GET")))
                // i nomi degli header non distinguono maiuscole e minuscole
                .andExpect(header().string("Access-Control-Allow-Headers", containsStringIgnoringCase("authorization")))
                .andExpect(header().string("Access-Control-Max-Age", "3600"));
    }

    @Test
    void preflightDaUnSitoSconosciutoRifiutato() throws Exception {
        mockMvc.perform(options("/api/v1/me/conti")
                        .header("Origin", "https://sito-malevolo.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void laRispostaVeraPermetteAlBrowserDiLeggereIlCorrelationId() throws Exception {
        mockMvc.perform(get("/api/v1/prodotti").header("Origin", FRONTEND))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", FRONTEND))
                .andExpect(header().string("Access-Control-Expose-Headers", containsString("X-Correlation-Id")));
    }
}
