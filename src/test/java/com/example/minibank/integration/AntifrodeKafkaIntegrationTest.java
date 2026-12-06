package com.example.minibank.integration;

import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;
import com.example.minibank.eventi.avro.BonificoEseguito;
import com.example.minibank.eventi.KafkaConfig;
import com.example.minibank.repository.ClienteRepository;
import com.example.minibank.repository.model.ClienteEntity;
import com.example.minibank.service.BonificoService;
import com.example.minibank.service.ContoService;
import com.example.minibank.support.ContainerCondivisi;
import com.example.minibank.support.TestDiIntegrazione;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Lezione 20: bonifico → evento su Kafka (broker vero in container) → consumer antifrode → segnalazioni.
 * <p>
 * Tutto è <b>asincrono</b>: dopo il bonifico la segnalazione non c'è ancora. Il test aspetta con Awaitility
 * (mai {@code Thread.sleep}: o aspetta troppo, o troppo poco).
 */
@TestDiIntegrazione
class AntifrodeKafkaIntegrationTest {

    private static final Duration ATTESA_MASSIMA = Duration.ofSeconds(30);

    @Autowired
    private BonificoService bonificoService;

    @Autowired
    private ContoService contoService;

    @Autowired
    private ClienteRepository clienteRepository;

    @Autowired
    private KafkaTemplate<String, BonificoEseguito> kafkaTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MockMvc mockMvc;

    private Iban ordinante;
    private Iban beneficiario;

    @BeforeEach
    void apriDueConti() {
        ordinante = contoService.apriConto(cliente("Mario").getId(), Importo.di("50000")).iban();
        beneficiario = contoService.apriConto(cliente("Anna").getId(), Importo.ZERO).iban();
    }

    @Test
    void unBonificoDiImportoElevatoVieneSegnalato() {
        String riferimento = bonificoService.esegui(ordinante, beneficiario, Importo.di("15000"), "Acquisto auto").riferimento();

        await().atMost(ATTESA_MASSIMA).untilAsserted(() ->
                assertThat(motiviSegnalati(ordinante)).containsExactly("IMPORTO_ELEVATO"));
        assertThat(jdbcTemplate.queryForObject("SELECT riferimento FROM segnalazioni_antifrode WHERE iban_ordinante = ?",
                String.class, ordinante.valore())).isEqualTo(riferimento);
    }

    @Test
    void unBonificoNormaleNonVieneSegnalato() {
        bonificoService.esegui(ordinante, beneficiario, Importo.di("100"), "Cena");

        await().atMost(ATTESA_MASSIMA).until(() -> analizzati(ordinante) == 1);
        assertThat(motiviSegnalati(ordinante)).isEmpty();
    }

    @Test
    void troppiBonificiRavvicinatiVengonoSegnalatiUnaVolta() {
        for (int i = 1; i <= 5; i++) {
            bonificoService.esegui(ordinante, beneficiario, Importo.di("10"), "Bonifico " + i);
        }

        // Il limite è 3 al minuto: il 4° fa scattare la segnalazione, il 5° non ne crea un'altra
        await().atMost(ATTESA_MASSIMA).until(() -> analizzati(ordinante) == 5);
        assertThat(motiviSegnalati(ordinante)).containsExactly("BONIFICI_RAVVICINATI");
    }

    @Test
    void loStessoEventoConsegnatoDueVolteVieneAnalizzatoUnaVolta() {
        // Simuliamo la consegna "almeno una volta": lo stesso evento (stesso id) arriva due volte
        BonificoEseguito evento = evento(ordinante, "20000.00");
        kafkaTemplate.send(KafkaConfig.TOPIC_BONIFICI, evento.getIbanOrdinante(), evento);
        kafkaTemplate.send(KafkaConfig.TOPIC_BONIFICI, evento.getIbanOrdinante(), evento);
        // Un terzo evento con la stessa chiave (stessa partizione, quindi letto DOPO i due precedenti)
        kafkaTemplate.send(KafkaConfig.TOPIC_BONIFICI, evento.getIbanOrdinante(), evento(ordinante, "1.00"));

        await().atMost(ATTESA_MASSIMA).until(() -> analizzati(ordinante) == 2);
        assertThat(motiviSegnalati(ordinante)).containsExactly("IMPORTO_ELEVATO");
    }

    @Test
    void unMessaggioIlleggibileFinisceNelDeadLetterTopicEIlConsumerVaAvanti() {
        // Lezione 21: non è Avro (manca il "magic byte" iniziale con l'id dello schema)
        String veleno = "questo non è Avro " + UUID.randomUUID();
        try (KafkaProducer<String, String> produttore = new KafkaProducer<>(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, ContainerCondivisi.kafkaBootstrapServers()),
                new StringSerializer(), new StringSerializer())) {
            produttore.send(new ProducerRecord<>(KafkaConfig.TOPIC_BONIFICI, ordinante.valore(), veleno));
        }
        // Subito dopo, un bonifico valido sullo stesso conto (stessa partizione): deve essere elaborato
        bonificoService.esegui(ordinante, beneficiario, Importo.di("12000"), "Dopo il veleno");

        await().atMost(ATTESA_MASSIMA).untilAsserted(() ->
                assertThat(motiviSegnalati(ordinante)).containsExactly("IMPORTO_ELEVATO"));
        assertThat(messaggiNelDlt()).contains(veleno);
    }

    @Test
    @WithMockUser(roles = "OPERATORE")
    void lOperatoreConsultaLeSegnalazioni() throws Exception {
        bonificoService.esegui(ordinante, beneficiario, Importo.di("30000"), "Investimento");
        await().atMost(ATTESA_MASSIMA).until(() -> !motiviSegnalati(ordinante).isEmpty());

        mockMvc.perform(get("/api/v1/operazioni/segnalazioni"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].ibanOrdinante").value(ordinante.valore()))
                .andExpect(jsonPath("$[0].motivo").value("IMPORTO_ELEVATO"));
    }

    @Test
    @WithMockUser(roles = "CLIENTE")
    void unClienteNonVedeLeSegnalazioni() throws Exception {
        mockMvc.perform(get("/api/v1/operazioni/segnalazioni")).andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------------------------------------

    private List<String> motiviSegnalati(Iban iban) {
        return jdbcTemplate.queryForList("SELECT motivo FROM segnalazioni_antifrode WHERE iban_ordinante = ? ORDER BY id",
                String.class, iban.valore());
    }

    private int analizzati(Iban iban) {
        Integer n = jdbcTemplate.queryForObject("SELECT count(*) FROM bonifici_analizzati WHERE iban_ordinante = ?",
                Integer.class, iban.valore());
        return n == null ? 0 : n;
    }

    private List<String> messaggiNelDlt() {
        List<String> valori = new ArrayList<>();
        try (KafkaConsumer<String, String> lettore = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, ContainerCondivisi.kafkaBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-dlt-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest"),
                new StringDeserializer(), new StringDeserializer())) {
            lettore.subscribe(List.of(KafkaConfig.TOPIC_BONIFICI_DLT));
            long fine = System.currentTimeMillis() + 10_000;
            while (System.currentTimeMillis() < fine) {
                for (ConsumerRecord<String, String> record : lettore.poll(Duration.ofMillis(500))) {
                    valori.add(record.value());
                }
                if (!valori.isEmpty()) {
                    break;
                }
            }
        }
        return valori;
    }

    private static BonificoEseguito evento(Iban iban, String importo) {
        return BonificoEseguito.newBuilder()
                .setIdEvento(UUID.randomUUID().toString())
                .setRiferimento(UUID.randomUUID().toString())
                .setIbanOrdinante(iban.valore())
                .setIbanBeneficiario("IT60X0542811101000000123456")
                .setImporto(new BigDecimal(importo))
                .setDataOra(Instant.now().truncatedTo(ChronoUnit.MILLIS))
                .build();
    }

    private ClienteEntity cliente(String nome) {
        ClienteEntity cliente = new ClienteEntity();
        cliente.setNome(nome);
        cliente.setCognome("Test");
        cliente.setCodiceFiscale(String.format("TST%013d", ThreadLocalRandom.current().nextLong(1_000_000_000_000L)));
        cliente.setEmail(nome.toLowerCase() + "@example.com");
        cliente.setDataNascita(LocalDate.of(1980, 1, 1));
        return clienteRepository.save(cliente);
    }
}
