package com.example.minibank.integration;

import com.example.minibank.domain.Importo;
import com.example.minibank.repository.ClienteRepository;
import com.example.minibank.repository.model.ClienteEntity;
import com.example.minibank.service.BonificoService;
import com.example.minibank.service.ContoService;
import com.example.minibank.support.TestDiIntegrazione;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Lezione 23: gli endpoint dell'Actuator e chi può vederli.
 * Nei test l'Actuator è sulla stessa porta dell'applicazione (la porta separata la usano i profili docker e prod).
 */
@TestDiIntegrazione
class ActuatorIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BonificoService bonificoService;

    @Autowired
    private ContoService contoService;

    @Autowired
    private ClienteRepository clienteRepository;

    @Value("${minibank.accrediti.cartella}")
    private Path cartellaAccrediti;

    @BeforeEach
    void cartellaDegliAccreditiPresente() throws IOException {
        Files.createDirectories(cartellaAccrediti);
    }

    @Test
    void loStatoEPubblicoMaSenzaDettagli() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    @WithMockUser(roles = "OPERATORE")
    void lOperatoreVedeIDettagliDiOgniComponente() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.db.status").value("UP"))
                .andExpect(jsonPath("$.components.mongo.status").value("UP"))
                .andExpect(jsonPath("$.components.cartellaAccrediti.status").value("UP"))
                .andExpect(jsonPath("$.components.cartellaAccrediti.details.cartella").exists());
    }

    @Test
    void sondeDiLivenessEReadiness() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness")).andExpect(jsonPath("$.status").value("UP"));
        mockMvc.perform(get("/actuator/health/readiness")).andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void leInformazioniDellApplicazione() throws Exception {
        mockMvc.perform(get("/actuator/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.app.nome").value("MiniBank"))
                .andExpect(jsonPath("$.java.version").exists());
    }

    @Test
    void leMetricheRichiedonoUnOperatore() throws Exception {
        mockMvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "CLIENTE")
    void unClienteNonVedeLeMetriche() throws Exception {
        mockMvc.perform(get("/actuator/metrics")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "OPERATORE")
    void ilContatoreDeiBonificiCresceAOgniBonifico() throws Exception {
        var ordinante = contoService.apriConto(cliente("Mario", "MTRRSS80A01F205X").getId(), Importo.di("1000")).iban();
        var beneficiario = contoService.apriConto(cliente("Anna", "MTRBNC85M41F205X").getId(), Importo.ZERO).iban();

        bonificoService.esegui(ordinante, beneficiario, Importo.di("250"), "Prova metriche");

        mockMvc.perform(get("/actuator/metrics/minibank.bonifici.eseguiti"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.measurements[0].value", greaterThanOrEqualTo(1.0)));
        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("minibank_bonifici_eseguiti_total{application=\"minibank\"}")))
                .andExpect(content().string(containsString("minibank_bonifici_importo_euro_count")));
    }

    @Test
    @WithMockUser(roles = "OPERATORE")
    void ilLivelloDiLogSiCambiaAApplicazioneAccesa() throws Exception {
        mockMvc.perform(post("/actuator/loggers/com.example.minibank.integrazione")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"configuredLevel\":\"DEBUG\"}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/actuator/loggers/com.example.minibank.integrazione"))
                .andExpect(jsonPath("$.effectiveLevel").value("DEBUG"));

        // Si rimette com'era (null = eredita dal package padre)
        mockMvc.perform(post("/actuator/loggers/com.example.minibank.integrazione")
                .contentType(MediaType.APPLICATION_JSON).content("{\"configuredLevel\":null}"));
    }

    private ClienteEntity cliente(String nome, String codiceFiscale) {
        ClienteEntity cliente = new ClienteEntity();
        cliente.setNome(nome);
        cliente.setCognome("Test");
        cliente.setCodiceFiscale(codiceFiscale);
        cliente.setEmail(nome.toLowerCase() + ".metriche@example.com");
        cliente.setDataNascita(LocalDate.of(1980, 1, 1));
        return clienteRepository.save(cliente);
    }
}
