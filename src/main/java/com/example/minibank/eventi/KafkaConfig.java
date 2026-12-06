package com.example.minibank.eventi;

import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.DeserializationException;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.util.backoff.FixedBackOff;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Topic e gestione degli errori dei consumer Kafka (lezione 20).
 */
@Slf4j
@Configuration
public class KafkaConfig {

    public static final String TOPIC_BONIFICI = "minibank.bonifici";
    public static final String TOPIC_BONIFICI_DLT = "minibank.bonifici.dlt";

    /**
     * Il topic dei bonifici, creato all'avvio se non esiste (KafkaAdmin di Spring Boot).
     * 3 partizioni: fino a 3 consumer dello stesso gruppo possono lavorare in parallelo.
     */
    @Bean
    public NewTopic topicBonifici() {
        return TopicBuilder.name(TOPIC_BONIFICI).partitions(3).replicas(1).build();
    }

    /** Il "dead letter topic": dove finiscono i messaggi che non si riesce a elaborare. */
    @Bean
    public NewTopic topicBonificiDlt() {
        return TopicBuilder.name(TOPIC_BONIFICI_DLT).partitions(1).replicas(1).build();
    }

    /**
     * Se il listener fallisce: 2 nuovi tentativi a distanza di 1 secondo (un errore temporaneo, es. il database
     * occupato, può risolversi), poi il messaggio va nel <b>DLT</b> e il consumer passa al successivo.
     * Senza DLT un messaggio "avvelenato" bloccherebbe la partizione per sempre.
     * Gli errori di deserializzazione (JSON illeggibile) non si ritentano: fallirebbero sempre uguali.
     * <p>
     * Un messaggio illeggibile arriva al recoverer come {@code byte[]} grezzo: per ricopiarlo nel DLT così com'è serve
     * un template con {@link ByteArraySerializer}. Gli altri valori usano il template JSON di Spring Boot.
     */
    @Bean
    public DefaultErrorHandler gestoreErroriKafka(KafkaTemplate<Object, Object> kafkaTemplate,
                                                  ProducerFactory<Object, Object> producerFactory) {
        KafkaTemplate<Object, Object> templateGrezzo = new KafkaTemplate<>(producerFactory.copyWithConfigurationOverride(
                Map.of(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class)));
        Map<Class<?>, KafkaOperations<?, ?>> templatePerTipo = new LinkedHashMap<>();
        templatePerTipo.put(byte[].class, templateGrezzo);
        templatePerTipo.put(Object.class, kafkaTemplate);
        DeadLetterPublishingRecoverer versoDlt = new DeadLetterPublishingRecoverer(templatePerTipo,
                (record, errore) -> new TopicPartition(TOPIC_BONIFICI_DLT, 0));
        DefaultErrorHandler gestore = new DefaultErrorHandler((record, errore) -> {
            log.error("Messaggio partizione {} offset {} spostato nel DLT: {}", record.partition(), record.offset(),
                    NestedExceptionUtils.getMostSpecificCause(errore).getMessage());
            versoDlt.accept(record, errore);
        }, new FixedBackOff(1000L, 2));
        gestore.addNotRetryableExceptions(DeserializationException.class);
        return gestore;
    }
}
