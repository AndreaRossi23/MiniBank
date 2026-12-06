package com.example.minibank.integration;

import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;
import com.example.minibank.repository.ClienteRepository;
import com.example.minibank.repository.ContoRepository;
import com.example.minibank.repository.RichiestaEstrattoRepository;
import com.example.minibank.repository.model.ClienteEntity;
import com.example.minibank.repository.model.RichiestaEstrattoEntity;
import com.example.minibank.service.ContoService;
import com.example.minibank.support.TestDiIntegrazione;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * L'estratto conto asincrono (lezione 18): richiesta, attesa, download.
 * <p>
 * Testare codice asincrono: non si usa {@code Thread.sleep} "a occhio" (lento e instabile), si usa <b>Awaitility</b>:
 * "riprova questa verifica finché passa, al massimo per 10 secondi".
 */
@TestDiIntegrazione
@WithMockUser(roles = "OPERATORE")
class EstrattoContoIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ClienteRepository clienteRepository;

    @Autowired
    private ContoRepository contoRepository;

    @Autowired
    private RichiestaEstrattoRepository richiestaEstrattoRepository;

    @Autowired
    private ContoService contoService;

    private Iban iban;
    private Long clienteId;

    @BeforeEach
    void contoConMovimenti() {
        ClienteEntity cliente = new ClienteEntity();
        cliente.setNome("Elena");
        cliente.setCognome("Estratto");
        cliente.setCodiceFiscale("STRLNE80A41F205X");
        cliente.setEmail("elena@example.com");
        cliente.setDataNascita(LocalDate.of(1980, 1, 1));
        clienteId = clienteRepository.save(cliente).getId();
        iban = contoService.apriConto(clienteId, Importo.di("500")).iban();
        contoService.versa(iban, Importo.di("120.50"), "Rimborso \"spese\"");
    }

    private String meseCorrente() {
        return YearMonth.now().toString();
    }

    @Test
    void richiestaAttesaEDownload() throws Exception {
        MvcResult accettata = mockMvc.perform(post("/api/v1/conti/" + iban.valore() + "/estratti").param("mese", meseCorrente()))
                .andExpect(status().isAccepted())
                .andExpect(header().exists("Location"))
                .andReturn();
        String id = JsonPath.read(accettata.getResponse().getContentAsString(), "$.id");

        // In background: aspettiamo che lo stato diventi PRONTO.
        // pollInSameThread(): di default Awaitility verifica da un altro thread, che non avrebbe l'utente
        // finto di @WithMockUser (il contesto di sicurezza è legato al thread) e riceverebbe 401.
        await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(100)).pollInSameThread().untilAsserted(() ->
                mockMvc.perform(get("/api/v1/estratti/" + id)).andExpect(jsonPath("$.stato").value("PRONTO")));

        String csv = mockMvc.perform(get("/api/v1/estratti/" + id + "/csv"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("estratto-" + iban.valore())))
                .andReturn().getResponse().getContentAsString();
        assertThat(csv.lines()).hasSize(3)
                .first().isEqualTo("data;tipo;importo;causale;saldo");
        assertThat(csv).contains(";ACCREDITO;120.50;\"Rimborso \"\"spese\"\"\";620.50");
    }

    @Test
    void finCheNonEProntoIlCsvRisponde409() throws Exception {
        // Una richiesta salvata senza evento: resta IN_CORSO
        RichiestaEstrattoEntity inCorso = richiestaEstrattoRepository.save(
                new RichiestaEstrattoEntity(contoRepository.findByIban(iban).orElseThrow(), YearMonth.now()));

        mockMvc.perform(get("/api/v1/estratti/" + inCorso.getId() + "/csv"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ESTRATTO_NON_PRONTO"));
    }

    @Test
    void estrattoInesistente() throws Exception {
        mockMvc.perform(get("/api/v1/estratti/non-esiste"))
                .andExpect(status().isNotFound());
    }

    @Test
    void unClienteVedeSoloISuoiEstratti() throws Exception {
        RichiestaEstrattoEntity estratto = richiestaEstrattoRepository.save(
                new RichiestaEstrattoEntity(contoRepository.findByIban(iban).orElseThrow(), YearMonth.now()));

        // jwt(): un token finto, con i claim che vogliamo, senza passare dal login
        mockMvc.perform(get("/api/v1/estratti/" + estratto.getId())
                        .with(jwt().jwt(j -> j.claim("cliente_id", clienteId)).authorities(new SimpleGrantedAuthority("ROLE_CLIENTE"))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/estratti/" + estratto.getId())
                        .with(jwt().jwt(j -> j.claim("cliente_id", clienteId + 999)).authorities(new SimpleGrantedAuthority("ROLE_CLIENTE"))))
                .andExpect(status().isForbidden());
    }
}
