package com.example.minibank.batch;

import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;
import com.example.minibank.repository.ClienteRepository;
import com.example.minibank.repository.model.ClienteEntity;
import com.example.minibank.service.ContoService;
import com.example.minibank.support.TestDiIntegrazione;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Il job dei bonifici massivi (lezione 19) dall'upload del file fino ai saldi sul database.
 */
@TestDiIntegrazione
@WithMockUser(roles = "OPERATORE")
class BonificiMassiviIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ClienteRepository clienteRepository;

    @Autowired
    private ContoService contoService;

    private Iban azienda;
    private Iban dipendente1;
    private Iban dipendente2;

    @BeforeEach
    void conti() {
        azienda = conto("Azienda", "ZNDSPA80A01F205X", "5000");
        dipendente1 = conto("Uno", "NOUDPN80A01F205X", "0");
        dipendente2 = conto("Due", "DUEDPN80A01F205X", "0");
    }

    private Iban conto(String nome, String codiceFiscale, String deposito) {
        ClienteEntity cliente = new ClienteEntity();
        cliente.setNome(nome);
        cliente.setCognome("Batch");
        cliente.setCodiceFiscale(codiceFiscale);
        cliente.setEmail(nome.toLowerCase() + "@example.com");
        cliente.setDataNascita(LocalDate.of(1980, 1, 1));
        return contoService.apriConto(clienteRepository.save(cliente).getId(), Importo.di(deposito)).iban();
    }

    private String file() {
        return String.join("\n",
                "ibanOrdinante;ibanBeneficiario;importo;causale",
                azienda.valore() + ";" + dipendente1.valore() + ";1500.00;Stipendio dicembre",          // ok
                azienda.valore() + ";" + dipendente2.valore() + ";1800.00;Stipendio dicembre",          // ok
                azienda.valore() + ";IT00XNONVALIDO;100.00;IBAN sbagliato",                             // processor
                azienda.valore() + ";" + dipendente1.valore() + ";-5;Importo negativo",                 // processor
                azienda.valore() + ";" + dipendente1.valore() + ";10.00",                               // colonne: reader
                dipendente1.valore() + ";" + azienda.valore() + ";99999.00;Saldo insufficiente",       // writer: massimale
                dipendente2.valore() + ";" + azienda.valore() + ";2000.00;Oltre il saldo",              // writer: saldo
                "") ;
    }

    private String carica(String contenuto) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "stipendi.csv", "text/csv",
                contenuto.getBytes(StandardCharsets.UTF_8));
        String risposta = mockMvc.perform(multipart("/api/v1/operazioni/bonifici-massivi").file(file))
                .andExpect(status().isAccepted())
                .andExpect(header().exists("Location"))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(risposta, "$.idEsecuzione").toString();
    }

    private void attendiFine(String id) {
        await().atMost(Duration.ofSeconds(20)).pollInSameThread().untilAsserted(() ->
                mockMvc.perform(get("/api/v1/operazioni/bonifici-massivi/" + id))
                        .andExpect(jsonPath("$.stato").value("COMPLETED")));
    }

    @Test
    void eseguiIBuoniEScartaICattivi() throws Exception {
        String id = carica(file());
        attendiFine(id);

        String esito = mockMvc.perform(get("/api/v1/operazioni/bonifici-massivi/" + id))
                .andExpect(jsonPath("$.righeLette").value(7))
                .andExpect(jsonPath("$.bonificiEseguiti").value(2))
                .andExpect(jsonPath("$.righeScartate").value(5))
                .andReturn().getResponse().getContentAsString();
        List<String> motivi = JsonPath.read(esito, "$.scarti[*].motivo");
        assertThat(motivi).contains("IBAN beneficiario non valido", "saldo insufficiente",
                "riga illeggibile (numero di colonne errato)");

        assertThat(contoService.trova(azienda).saldo()).isEqualTo(Importo.di("1700.00"));
        assertThat(contoService.trova(dipendente1).saldo()).isEqualTo(Importo.di("1500.00"));
        assertThat(contoService.trova(dipendente2).saldo()).isEqualTo(Importo.di("1800.00"));
    }

    @Test
    void loStessoFileNonSiElaboraDueVolte() throws Exception {
        String contenuto = file();
        attendiFine(carica(contenuto));

        mockMvc.perform(multipart("/api/v1/operazioni/bonifici-massivi")
                        .file(new MockMultipartFile("file", "copia.csv", "text/csv", contenuto.getBytes(StandardCharsets.UTF_8))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("FILE_GIA_ELABORATO"));
        assertThat(contoService.trova(azienda).saldo()).isEqualTo(Importo.di("1700.00")); // stipendi pagati una volta sola
    }

    @Test
    void fileVuotoEdEsecuzioneInesistente() throws Exception {
        mockMvc.perform(multipart("/api/v1/operazioni/bonifici-massivi")
                        .file(new MockMultipartFile("file", "vuoto.csv", "text/csv", new byte[0])))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/operazioni/bonifici-massivi/999999"))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(roles = "CLIENTE")
    void unClienteNonCaricaFileMassivi() throws Exception {
        mockMvc.perform(multipart("/api/v1/operazioni/bonifici-massivi")
                        .file(new MockMultipartFile("file", "x.csv", "text/csv", "x".getBytes(StandardCharsets.UTF_8))))
                .andExpect(status().isForbidden());
    }
}
