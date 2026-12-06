package com.example.minibank.integration;

import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;
import com.example.minibank.repository.ClienteRepository;
import com.example.minibank.repository.ContoRepository;
import com.example.minibank.repository.MovimentoRepository;
import com.example.minibank.repository.model.ContoEntity;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La migrazione dei dati demo (lezione 10) usa sintassi solo PostgreSQL ({@code ON CONFLICT}):
 * con H2 non era testabile. Con Testcontainers sì.
 * <p>
 * Questo test ha un PostgreSQL <b>tutto suo</b> ({@code @Container} nella classe, non quello condiviso),
 * perché carica i dati demo e non deve sporcare il database degli altri test.
 * {@code @Testcontainers} + {@code @Container} è il modo "standard" con JUnit: il container nasce e muore con la classe.
 */
// Questo test non usa Kafka: niente consumer e niente creazione dei topic (non c'è un broker da raggiungere)
@SpringBootTest(properties = {"spring.flyway.locations=classpath:db/migration,classpath:db/dati-demo",
        "spring.kafka.listener.auto-startup=false", "spring.kafka.admin.auto-create=false"})
@ActiveProfiles("test")
@Testcontainers
class DatiDemoMigrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16");

    @Autowired
    private ClienteRepository clienteRepository;

    @Autowired
    private ContoRepository contoRepository;

    @Autowired
    private MovimentoRepository movimentoRepository;

    @Autowired
    private Flyway flyway;

    @Autowired
    private DataSource dataSource;

    @Test
    void tutteLeMigrazioniSonoApplicate() {
        assertThat(flyway.info().applied())
                .extracting(MigrationInfo::getDescription)
                .containsExactly("crea tabella clienti", "crea tabelle conti e movimenti",
                        "indici estratto conto", "crea tabella utenti", "crea tabella richieste estratto", "metadati spring batch", "crea tabella scarti bonifici", "crea tabelle antifrode", "dati demo");
    }

    @Test
    void iDatiDemoVengonoCaricati() {
        assertThat(clienteRepository.findByCodiceFiscale("FRRLCU85M41F205Z")).isPresent();
        assertThat(contoRepository.findByIban(Iban.di("IT56X9999901600900000000001")))
                .get().extracting(ContoEntity::getSaldo).isEqualTo(Importo.di("2500.00"));
    }

    @Test
    void loScriptRepeatableEIdempotente() {
        long clienti = clienteRepository.count();
        long conti = contoRepository.count();
        long movimenti = movimentoRepository.count();

        // Eseguiamo di nuovo lo script, come farebbe Flyway se il file cambiasse: non deve duplicare nulla
        new ResourceDatabasePopulator(new ClassPathResource("db/dati-demo/R__dati_demo.sql")).execute(dataSource);

        assertThat(clienteRepository.count()).isEqualTo(clienti);
        assertThat(contoRepository.count()).isEqualTo(conti);
        assertThat(movimentoRepository.count()).isEqualTo(movimenti);
    }
}
