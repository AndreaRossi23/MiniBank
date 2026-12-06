package com.example.minibank.integration;

import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;
import com.example.minibank.integrazione.AccreditiInArrivoRoute;
import com.example.minibank.repository.ClienteRepository;
import com.example.minibank.repository.model.ClienteEntity;
import com.example.minibank.service.ContoService;
import com.example.minibank.support.TestDiIntegrazione;
import org.apache.camel.CamelContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.util.FileSystemUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Lezione 22: i flussi di accrediti elaborati dalle route Camel, dai due canali (cartella e REST),
 * con database vero. La route sulla cartella la avvia solo questo test (nel profilo test è spenta).
 */
@TestDiIntegrazione
class AccreditiInArrivoIntegrationTest {

    private static final Duration ATTESA_MASSIMA = Duration.ofSeconds(20);

    @Autowired
    private CamelContext camelContext;

    @Autowired
    private ContoService contoService;

    @Autowired
    private ClienteRepository clienteRepository;

    @Autowired
    private MockMvc mockMvc;

    @Value("${minibank.accrediti.cartella}")
    private Path cartella;

    private Iban conto;

    @BeforeEach
    void preparaContoECartella() throws IOException {
        conto = contoService.apriConto(cliente().getId(), Importo.di("100")).iban();
        FileSystemUtils.deleteRecursively(cartella);
        Files.createDirectories(cartella);
    }

    @AfterEach
    void fermaLaRoute() throws Exception {
        camelContext.getRouteController().stopRoute(AccreditiInArrivoRoute.ROUTE_DA_FILE);
    }

    @Test
    void unFlussoDepositatoInCartellaVieneElaboratoESpostatoTraGliElaborati() throws Exception {
        camelContext.getRouteController().startRoute(AccreditiInArrivoRoute.ROUTE_DA_FILE);

        Files.writeString(cartella.resolve("flusso-001.xml"), flusso("RIF-A1", "RIF-A2"));

        await().atMost(ATTESA_MASSIMA).until(() -> trova("flusso-001.xml", "elaborati").isPresent());
        assertThat(contoService.trova(conto).saldo()).isEqualTo(Importo.di("400"));   // 100 + 150 + 150
        // Lo scarto (IBAN di un conto che non esiste) finisce nel CSV da restituire alla banca mittente
        await().atMost(ATTESA_MASSIMA).until(() -> Files.exists(cartella.resolve("scarti/flusso-001-scarti.csv")));
        assertThat(Files.readString(cartella.resolve("scarti/flusso-001-scarti.csv")))
                .contains("RIF-SCARTO;Conto IT60X0542811101000000123456 non trovato");
    }

    @Test
    void unFileNonConformeAlloSchemaFinisceTraGliErrori() throws Exception {
        camelContext.getRouteController().startRoute(AccreditiInArrivoRoute.ROUTE_DA_FILE);

        Files.writeString(cartella.resolve("sbagliato.xml"), "<flussoAccrediti idFlusso=\"X\" bancaMittente=\"03069\"/>");

        await().atMost(ATTESA_MASSIMA).until(() -> trova("sbagliato.xml", "errori").isPresent());
        assertThat(contoService.trova(conto).saldo()).isEqualTo(Importo.di("100"));
    }

    @Test
    @WithMockUser(roles = "OPERATORE")
    void loStessoFlussoInviatoDueVolteNonAccreditaDueVolte() throws Exception {
        String xml = flusso("RIF-B1", "RIF-B2");

        mockMvc.perform(post("/api/v1/operazioni/accrediti").contentType(MediaType.APPLICATION_XML).content(xml))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registrati").value(2))
                .andExpect(jsonPath("$.giaRegistrati").value(0))
                .andExpect(jsonPath("$.scarti[0].riferimento").value("RIF-SCARTO"));

        mockMvc.perform(post("/api/v1/operazioni/accrediti").contentType(MediaType.APPLICATION_XML).content(xml))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registrati").value(0))
                .andExpect(jsonPath("$.giaRegistrati").value(2));

        assertThat(contoService.trova(conto).saldo()).isEqualTo(Importo.di("400"));
    }

    @Test
    @WithMockUser(roles = "OPERATORE")
    void unXmlNonValidoViaRestRisponde400() throws Exception {
        mockMvc.perform(post("/api/v1/operazioni/accrediti").contentType(MediaType.APPLICATION_XML)
                        .content("<flussoAccrediti><accredito/></flussoAccrediti>"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FLUSSO_NON_VALIDO"))
                .andExpect(jsonPath("$.message", containsString("Flusso di accrediti non valido")));
    }

    @Test
    @WithMockUser(roles = "CLIENTE")
    void unClienteNonPuoCaricareFlussi() throws Exception {
        mockMvc.perform(post("/api/v1/operazioni/accrediti").contentType(MediaType.APPLICATION_XML).content(flusso("X", "Y")))
                .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------------------------------------

    /** Due accrediti da 150 € sul conto del test e uno su un conto che non esiste. */
    private String flusso(String riferimento1, String riferimento2) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <flussoAccrediti idFlusso="FLX-TEST" bancaMittente="03069">
                  %s
                  %s
                  %s
                </flussoAccrediti>
                """.formatted(accredito(riferimento1, conto.valore()), accredito(riferimento2, conto.valore()),
                accredito("RIF-SCARTO", "IT60X0542811101000000123456"));
    }

    private static String accredito(String riferimento, String iban) {
        return """
                <accredito>
                  <riferimento>%s</riferimento>
                  <ordinante>Azienda Test Srl</ordinante>
                  <ibanBeneficiario>%s</ibanBeneficiario>
                  <importo>150.00</importo>
                  <causale>Prova</causale>
                </accredito>""".formatted(riferimento, iban);
    }

    private Optional<Path> trova(String nomeFile, String sottocartella) throws IOException {
        Path radice = cartella.resolve(sottocartella);
        if (!Files.exists(radice)) {
            return Optional.empty();
        }
        try (Stream<Path> file = Files.walk(radice)) {
            List<Path> trovati = file.filter(p -> p.getFileName().toString().equals(nomeFile)).toList();
            return trovati.stream().findFirst();
        }
    }

    private ClienteEntity cliente() {
        ClienteEntity cliente = new ClienteEntity();
        cliente.setNome("Giulia");
        cliente.setCognome("Test");
        cliente.setCodiceFiscale("GLITST80A41F205X");
        cliente.setEmail("giulia@example.com");
        cliente.setDataNascita(LocalDate.of(1980, 1, 1));
        return clienteRepository.save(cliente);
    }
}
