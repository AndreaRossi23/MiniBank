package com.example.minibank.integration;

import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;
import com.example.minibank.repository.ClienteRepository;
import com.example.minibank.repository.model.ClienteEntity;
import com.example.minibank.service.ContoService;
import com.example.minibank.support.TestDiIntegrazione;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Il canone mensile (lezione 18): lanciato dall'operatore con lo stesso codice usato dal job pianificato.
 */
@TestDiIntegrazione
@WithMockUser(roles = "OPERATORE")
class CanoneMensileIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ClienteRepository clienteRepository;

    @Autowired
    private ContoService contoService;

    private Iban contoCapiente;
    private Iban contoQuasiVuoto;

    @BeforeEach
    void conti() {
        ClienteEntity cliente = new ClienteEntity();
        cliente.setNome("Carla");
        cliente.setCognome("Canone");
        cliente.setCodiceFiscale("CNNCRL80A41F205X");
        cliente.setEmail("carla@example.com");
        cliente.setDataNascita(LocalDate.of(1980, 1, 1));
        Long id = clienteRepository.save(cliente).getId();
        contoCapiente = contoService.apriConto(id, Importo.di("100")).iban();
        contoQuasiVuoto = contoService.apriConto(id, Importo.di("1")).iban();
    }

    @Test
    void addebitaIlCanoneSenzaMandareIContiInRosso() throws Exception {
        mockMvc.perform(post("/api/v1/operazioni/canoni").param("mese", "2026-12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.addebitati").value(1))
                .andExpect(jsonPath("$.saldoInsufficiente").value(1));

        assertThat(contoService.trova(contoCapiente).saldo()).isEqualTo(Importo.di("98.00"));
        assertThat(contoService.trova(contoQuasiVuoto).saldo()).isEqualTo(Importo.di("1.00"));
    }

    @Test
    void rilanciatoPerLoStessoMeseNonAddebitaDueVolte() throws Exception {
        mockMvc.perform(post("/api/v1/operazioni/canoni").param("mese", "2026-12"));
        mockMvc.perform(post("/api/v1/operazioni/canoni").param("mese", "2026-12"))
                .andExpect(jsonPath("$.addebitati").value(0))
                .andExpect(jsonPath("$.giaAddebitati").value(1));

        assertThat(contoService.trova(contoCapiente).saldo()).isEqualTo(Importo.di("98.00"));
    }

    @Test
    void unMeseDiversoEUnNuovoAddebito() throws Exception {
        mockMvc.perform(post("/api/v1/operazioni/canoni").param("mese", "2026-12"));
        mockMvc.perform(post("/api/v1/operazioni/canoni").param("mese", "2027-01"))
                .andExpect(jsonPath("$.addebitati").value(1));

        assertThat(contoService.trova(contoCapiente).saldo()).isEqualTo(Importo.di("96.00"));
    }

    @Test
    @WithMockUser(roles = "CLIENTE")
    void unClienteNonPuoLanciareIlCanone() throws Exception {
        mockMvc.perform(post("/api/v1/operazioni/canoni").param("mese", "2026-12"))
                .andExpect(status().isForbidden());
    }
}
