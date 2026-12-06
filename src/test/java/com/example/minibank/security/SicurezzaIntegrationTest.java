package com.example.minibank.security;

import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;
import com.example.minibank.repository.ClienteRepository;
import com.example.minibank.repository.UtenteRepository;
import com.example.minibank.repository.model.ClienteEntity;
import com.example.minibank.repository.model.UtenteEntity;
import com.example.minibank.service.ContoService;
import com.example.minibank.support.TestDiIntegrazione;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockserver.integration.ClientAndServer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockserver.model.HttpRequest.request;
import static org.mockserver.model.HttpResponse.response;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * La sicurezza <b>vera</b> (lezione 14): utenti salvati su PostgreSQL con password BCrypt,
 * autenticazione HTTP Basic, regole per ruolo e per proprietà del conto.
 * <p>
 * Qui niente {@code @WithMockUser}: ogni richiesta porta le sue credenziali con {@code httpBasic(...)}.
 */
@TestDiIntegrazione
class SicurezzaIntegrationTest {

    private static final String PASSWORD = "Password#2026";

    private static final ClientAndServer servizioAntiriciclaggio = ClientAndServer.startClientAndServer(0);

    @DynamicPropertySource
    static void indirizzoServizioEsterno(DynamicPropertyRegistry registry) {
        registry.add("minibank.antiriciclaggio.base-url",
                () -> "http://localhost:" + servizioAntiriciclaggio.getLocalPort());
    }

    @AfterAll
    static void ferma() {
        servizioAntiriciclaggio.stop();
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ClienteRepository clienteRepository;

    @Autowired
    private UtenteRepository utenteRepository;

    @Autowired
    private ContoService contoService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private Iban contoDiLucia;
    private Iban contoDiPaolo;

    @BeforeEach
    void utentiEConti() {
        servizioAntiriciclaggio.reset();
        servizioAntiriciclaggio.when(request().withPath("/api/v1/verifiche"))
                .respond(response().withHeader("Content-Type", "application/json")
                        .withBody("{ \"esito\": \"CONSENTITO\", \"riferimento\": \"AML-SEC\" }"));

        ClienteEntity lucia = cliente("Lucia", "FRRLCU85M41F205Z");
        ClienteEntity paolo = cliente("Paolo", "SPSPLA78C12F839K");
        utenteRepository.save(UtenteEntity.cliente("lucia", passwordEncoder.encode(PASSWORD), lucia));
        utenteRepository.save(UtenteEntity.cliente("paolo", passwordEncoder.encode(PASSWORD), paolo));
        utenteRepository.save(UtenteEntity.operatore("operatore", passwordEncoder.encode(PASSWORD)));
        contoDiLucia = contoService.apriConto(lucia.getId(), Importo.di("1000")).iban();
        contoDiPaolo = contoService.apriConto(paolo.getId(), Importo.di("500")).iban();
    }

    private ClienteEntity cliente(String nome, String codiceFiscale) {
        ClienteEntity cliente = new ClienteEntity();
        cliente.setNome(nome);
        cliente.setCognome("Test");
        cliente.setCodiceFiscale(codiceFiscale);
        cliente.setEmail(nome.toLowerCase() + "@example.com");
        cliente.setDataNascita(LocalDate.of(1980, 1, 1));
        return clienteRepository.save(cliente);
    }

    @Test
    void senzaCredenzialiRisponde401NelFormatoDiMiniBank() throws Exception {
        mockMvc.perform(get("/api/v1/clienti"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NON_AUTENTICATO"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    void passwordSbagliataRisponde401() throws Exception {
        mockMvc.perform(get("/api/v1/clienti").with(httpBasic("operatore", "sbagliata")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void ilCatalogoEPubblico() throws Exception {
        mockMvc.perform(get("/api/v1/prodotti")).andExpect(status().isOk());
    }

    @Test
    void unClienteNonVedeLAnagraficaDiTutti() throws Exception {
        mockMvc.perform(get("/api/v1/clienti").with(httpBasic("lucia", PASSWORD)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESSO_NEGATO"));
    }

    @Test
    void lOperatoreVedeLAnagrafica() throws Exception {
        mockMvc.perform(get("/api/v1/clienti").with(httpBasic("operatore", PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void unClienteVedeSoloIPropriConti() throws Exception {
        mockMvc.perform(get("/api/v1/conti/" + contoDiLucia.valore()).with(httpBasic("lucia", PASSWORD)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/conti/" + contoDiPaolo.valore()).with(httpBasic("lucia", PASSWORD)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/conti/" + contoDiPaolo.valore() + "/movimenti").with(httpBasic("lucia", PASSWORD)))
                .andExpect(status().isForbidden());
        // Un conto che non esiste: 403 e non 404, per non rivelare quali IBAN esistono
        mockMvc.perform(get("/api/v1/conti/IT60X0542811101000000123456").with(httpBasic("lucia", PASSWORD)))
                .andExpect(status().isForbidden());
    }

    @Test
    void unClienteFaBonificiSoloDaUnContoProprio() throws Exception {
        String daPaoloALucia = """
                { "ibanOrdinante": "%s", "ibanBeneficiario": "%s", "importo": 10, "causale": "Furto" }"""
                .formatted(contoDiPaolo.valore(), contoDiLucia.valore());
        String daLuciaAPaolo = """
                { "ibanOrdinante": "%s", "ibanBeneficiario": "%s", "importo": 10, "causale": "Cena" }"""
                .formatted(contoDiLucia.valore(), contoDiPaolo.valore());

        mockMvc.perform(post("/api/v1/bonifici").with(httpBasic("lucia", PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON).content(daPaoloALucia))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/bonifici").with(httpBasic("lucia", PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON).content(daLuciaAPaolo))
                .andExpect(status().isCreated());
    }

    @Test
    void areaClienteMostraIDatiDelClienteCollegato() throws Exception {
        mockMvc.perform(get("/api/v1/me").with(httpBasic("lucia", PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("lucia"))
                .andExpect(jsonPath("$.cliente.codiceFiscale").value("FRRLCU85M41F205Z"));
        mockMvc.perform(get("/api/v1/me/conti").with(httpBasic("lucia", PASSWORD)))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].iban").value(contoDiLucia.valore()));
        // L'operatore non ha un'area cliente
        mockMvc.perform(get("/api/v1/me").with(httpBasic("operatore", PASSWORD)))
                .andExpect(status().isForbidden());
    }

    @Test
    void registrazioneOnlineEPrimoAccesso() throws Exception {
        String registrazione = """
                {
                  "datiAnagrafici": { "nome": "Sara", "cognome": "Romano", "codiceFiscale": "RMNSRA92T50L219W",
                                      "email": "sara.romano@example.com", "dataNascita": "1992-12-10" },
                  "username": "sara.romano",
                  "password": "Sicura#2026x"
                }""";
        mockMvc.perform(post("/api/v1/registrazione").contentType(MediaType.APPLICATION_JSON).content(registrazione))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/me").with(httpBasic("sara.romano", "Sicura#2026x")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cliente.nome").value("Sara"));

        // La password è salvata come hash BCrypt, mai in chiaro
        assertThat(utenteRepository.findByUsername("sara.romano")).get()
                .extracting(UtenteEntity::getPasswordHash).asString().startsWith("$2a$").doesNotContain("Sicura");

        // Stesso username: 409
        mockMvc.perform(post("/api/v1/registrazione").contentType(MediaType.APPLICATION_JSON).content(registrazione))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USERNAME_GIA_USATO"));
    }

    @Test
    void passwordDeboleRifiutata() throws Exception {
        mockMvc.perform(post("/api/v1/registrazione").contentType(MediaType.APPLICATION_JSON).content("""
                        {
                          "datiAnagrafici": { "nome": "Sara", "cognome": "Romano", "codiceFiscale": "RMNSRA92T50L219W",
                                              "email": "sara@example.com", "dataNascita": "1992-12-10" },
                          "username": "sara",
                          "password": "password"
                        }"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.dettagli[*].campo").value(org.hamcrest.Matchers.hasItem("password")));
    }
}
