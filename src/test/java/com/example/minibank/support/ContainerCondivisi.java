package com.example.minibank.support;

import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.mongodb.MongoDBContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * I database <b>veri</b> dei test (lezione 13), avviati in container Docker da Testcontainers.
 * <p>
 * <b>Pattern "singleton container"</b>: i container sono campi statici avviati una sola volta per tutta
 * l'esecuzione dei test e condivisi da tutte le classi di test. Avviare un PostgreSQL costa qualche
 * secondo: farlo per ogni classe renderebbe la build lentissima. Alla fine dei test un container di
 * servizio di Testcontainers (Ryuk) li rimuove.
 * <p>
 * {@code @ServiceConnection}: Spring Boot legge da solo indirizzo, porta e credenziali del container
 * (che cambiano a ogni esecuzione) e configura DataSource e MongoDB. Niente property da scrivere.
 * Si usa con {@code @ImportTestcontainers(ContainerCondivisi.class)} (vedi {@link TestDiIntegrazione}).
 */
public final class ContainerCondivisi {

    /** Stessa immagine del docker-compose.yml: i test girano sulla stessa versione della produzione. */
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");

    @ServiceConnection
    static final MongoDBContainer MONGO = new MongoDBContainer("mongo:8.0");

    /** Lezione 20: un broker Kafka vero (modalità KRaft), stessa immagine del compose. */
    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    static {
        POSTGRES.start();
        MONGO.start();
        KAFKA.start();
    }

    private ContainerCondivisi() {
    }

    /** Per i test che usano un producer/consumer Kafka "a mano", fuori da Spring. */
    public static String kafkaBootstrapServers() {
        return KAFKA.getBootstrapServers();
    }
}
