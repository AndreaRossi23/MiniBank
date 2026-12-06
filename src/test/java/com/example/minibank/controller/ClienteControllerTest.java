package com.example.minibank.controller;

import com.example.minibank.exception.ErrorCode;
import com.example.minibank.exception.MiniBankException;
import com.example.minibank.service.ClienteService;
import com.example.minibank.service.dto.ClienteDto;
import com.example.minibank.service.mapper.ClienteMapperImpl;
import com.example.minibank.security.RisposteErroreSicurezza;
import com.example.minibank.security.SecurityConfig;
import com.example.minibank.security.UtenteDetailsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.http.MediaType;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.authentication.AuthenticationManagerResolver;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <b>Slice test</b> del livello web: {@code @WebMvcTest} avvia solo la parte MVC di Spring
 * (controller, {@code @RestControllerAdvice}, filtri, Jackson, validazione), non service né database.
 * <p>
 * Il service è sostituito da un mock ({@code @MockitoBean}). Si verifica ciò che appartiene al controller:
 * URL, status code, JSON, validazione della request, traduzione delle eccezioni in errori HTTP.
 * {@link MockMvc} simula le richieste HTTP senza avviare un vero server.
 */
@WebMvcTest(ClienteController.class)
@ActiveProfiles("test")
@Import({ClienteMapperImpl.class, SecurityConfig.class, RisposteErroreSicurezza.class})
@WithMockUser(roles = "OPERATORE") // lezione 14: utente finto con ruolo operatore per tutti i test
class ClienteControllerTest {

    private static final String BODY_VALIDO = """
            {
              "nome": "Mario", "cognome": "Rossi", "codiceFiscale": "RSSMRA90E14F205X",
              "email": "mario.rossi@example.com", "dataNascita": "1990-05-14"
            }""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UtenteDetailsService utenteDetailsService; // richiesto da SecurityConfig, non usato

    @MockitoBean
    private AuthenticationManagerResolver<HttpServletRequest> risolutoreEmittenti; // lezioni 15-16: non usato con @WithMockUser

    @MockitoBean
    private ClienteService clienteService;

    @Test
    void registraRisponde201ConLocation() throws Exception {
        when(clienteService.registra(any())).thenReturn(new ClienteDto(7L, "Mario", "Rossi", "RSSMRA90E14F205X",
                "mario.rossi@example.com", LocalDate.of(1990, 5, 14), null, LocalDateTime.now()));

        mockMvc.perform(post("/api/v1/clienti").contentType(MediaType.APPLICATION_JSON).content(BODY_VALIDO))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/v1/clienti/7"))
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.nominativo").value("Mario Rossi"));
    }

    @Test
    void bodyNonValidoRisponde400ConICampiSbagliati() throws Exception {
        mockMvc.perform(post("/api/v1/clienti").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "nome": "Mario", "codiceFiscale": "ABC", "email": "no", "dataNascita": "1990-05-14" }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RICHIESTA_NON_VALIDA"))
                .andExpect(jsonPath("$.dettagli[*].campo").value(
                        org.hamcrest.Matchers.containsInAnyOrder("codiceFiscale", "cognome", "email")));
    }

    @Test
    void eccezioneDelServiceDiventa404() throws Exception {
        when(clienteService.trova(99L)).thenThrow(new MiniBankException(ErrorCode.CLIENTE_NON_TROVATO, 99L));

        mockMvc.perform(get("/api/v1/clienti/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CLIENTE_NON_TROVATO"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty())
                .andExpect(header().exists("X-Correlation-Id"));
    }

    @Test
    void idNonPositivoRisponde400() throws Exception {
        mockMvc.perform(get("/api/v1/clienti/0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.dettagli[0].campo").value("id"));
    }

    @Test
    void servizioEsternoGiuRisponde503() throws Exception {
        when(clienteService.registra(any()))
                .thenThrow(new MiniBankException(ErrorCode.SERVIZIO_ESTERNO_NON_DISPONIBILE, "antiriciclaggio"));

        mockMvc.perform(post("/api/v1/clienti").contentType(MediaType.APPLICATION_JSON).content(BODY_VALIDO))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVIZIO_ESTERNO_NON_DISPONIBILE"));
    }

    // Lezione 24: errori di formato e di metodo con il loro status, non 500 (bug trovato dai test delle API)
    @Test
    void contentTypeNonSupportatoRisponde415() throws Exception {
        mockMvc.perform(post("/api/v1/clienti").contentType(MediaType.APPLICATION_FORM_URLENCODED).content("nome=Mario"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("FORMATO_NON_SUPPORTATO"));
    }

    @Test
    void metodoNonSupportatoRisponde405() throws Exception {
        mockMvc.perform(delete("/api/v1/clienti"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METODO_NON_SUPPORTATO"));
    }
}
