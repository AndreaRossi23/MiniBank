package com.example.minibank.eventi;

import com.example.minibank.eventi.avro.BonificoEseguito;
import io.confluent.kafka.schemaregistry.avro.AvroSchema;
import io.confluent.kafka.schemaregistry.client.MockSchemaRegistryClient;
import io.confluent.kafka.serializers.KafkaAvroDeserializer;
import io.confluent.kafka.serializers.KafkaAvroSerializer;
import org.apache.avro.Schema;
import org.apache.avro.SchemaCompatibility;
import org.apache.avro.SchemaCompatibility.SchemaCompatibilityType;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Lezione 21: le regole di <b>evoluzione</b> dello schema, verificate con un test (e quindi a ogni build).
 * <p>
 * Producer e consumer si aggiornano in momenti diversi: per un periodo convivono messaggi v1 e v2.
 * <ul>
 *   <li><b>BACKWARD</b> (il default dello Schema Registry): il consumer con lo schema NUOVO legge i messaggi VECCHI;</li>
 *   <li><b>FORWARD</b>: il consumer con lo schema VECCHIO legge i messaggi NUOVI;</li>
 *   <li><b>FULL</b>: entrambe. Aggiungere un campo <i>con default</i> è FULL; senza default rompe BACKWARD.</li>
 * </ul>
 */
class SchemaEvoluzioneTest {

    private final Schema v1 = leggi("/avro/BonificoEseguito-v1.avsc");
    private final Schema v2 = BonificoEseguito.getClassSchema();

    @Test
    void ilNuovoSchemaLeggeIMessaggiScrittiConIlVecchio() {
        assertThat(SchemaCompatibility.checkReaderWriterCompatibility(v2, v1).getType())
                .isEqualTo(SchemaCompatibilityType.COMPATIBLE);
    }

    @Test
    void ilVecchioSchemaLeggeIMessaggiScrittiConIlNuovo() {
        assertThat(SchemaCompatibility.checkReaderWriterCompatibility(v1, v2).getType())
                .isEqualTo(SchemaCompatibilityType.COMPATIBLE);
    }

    @Test
    void unCampoNuovoSenzaDefaultNonECompatibile() {
        Schema sbagliato = new Schema.Parser().parse(v2.toString().replace(",\"default\":\"EUR\"", ""));

        assertThat(SchemaCompatibility.checkReaderWriterCompatibility(sbagliato, v1).getType())
                .isEqualTo(SchemaCompatibilityType.INCOMPATIBLE);
    }

    @Test
    void loSchemaRegistryRifiutaUnaVersioneIncompatibile() throws Exception {
        MockSchemaRegistryClient registry = new MockSchemaRegistryClient();
        registry.register("minibank.bonifici-value", new AvroSchema(v1));
        Schema sbagliato = new Schema.Parser().parse(v2.toString().replace(",\"default\":\"EUR\"", ""));

        assertThat(registry.testCompatibility("minibank.bonifici-value", new AvroSchema(v2))).isTrue();
        assertThat(registry.testCompatibility("minibank.bonifici-value", new AvroSchema(sbagliato))).isFalse();
    }

    @Test
    void unMessaggioSerializzatoContieneSoloLIdDelloSchemaEIDati() {
        MockSchemaRegistryClient registry = new MockSchemaRegistryClient();
        Map<String, Object> config = Map.of("schema.registry.url", "mock://non-usato", "specific.avro.reader", true);
        BonificoEseguito evento = ContrattoEventi.versoAvro(new BonificoEseguitoEvento("id-1", "rif-1",
                "IT02X9999901600900000000003", "IT72X9999901600900000000004", new BigDecimal("12000.00"), Instant.now()));

        try (KafkaAvroSerializer serializer = new KafkaAvroSerializer(registry, config);
             KafkaAvroDeserializer deserializer = new KafkaAvroDeserializer(registry, config)) {
            byte[] bytes = serializer.serialize("minibank.bonifici", evento);

            assertThat(bytes[0]).isZero();                         // "magic byte" del formato Confluent
            assertThat(bytes.length).isLessThan(150);              // nessun nome di campo nel messaggio: solo i valori
            BonificoEseguito letto = (BonificoEseguito) deserializer.deserialize("minibank.bonifici", bytes);
            assertThat(letto).isEqualTo(evento);
            assertThat(letto.getValuta()).isEqualTo("EUR");        // il default dello schema
            assertThat(ContrattoEventi.daAvro(letto).importo()).isEqualByComparingTo("12000.00");
        }
    }

    private static Schema leggi(String risorsa) {
        try (InputStream in = SchemaEvoluzioneTest.class.getResourceAsStream(risorsa)) {
            return new Schema.Parser().parse(in);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
