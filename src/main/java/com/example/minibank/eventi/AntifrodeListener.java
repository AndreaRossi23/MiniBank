package com.example.minibank.eventi;

import com.example.minibank.eventi.avro.BonificoEseguito;
import com.example.minibank.service.AntifrodeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

/**
 * Il consumer dell'antifrode (lezione 20): legge ogni bonifico eseguito e lo analizza.
 * <p>
 * {@code groupId}: i consumer con lo stesso gruppo si dividono le partizioni (ognuno legge una parte dei messaggi).
 * Un altro servizio con un gruppo diverso (es. le notifiche push) riceverebbe <b>tutti</b> i messaggi, indipendentemente.
 * <p>
 * L'antifrode è disaccoppiata dal bonifico: se è lenta o spenta, i bonifici continuano. I messaggi aspettano nel topic
 * e vengono letti quando torna disponibile (Kafka conserva l'offset del gruppo).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AntifrodeListener {

    private final AntifrodeService antifrodeService;

    @KafkaListener(topics = KafkaConfig.TOPIC_BONIFICI, groupId = "minibank-antifrode")
    public void riceviBonifico(@Payload BonificoEseguito evento,
                               @Header(KafkaHeaders.RECEIVED_PARTITION) int partizione,
                               @Header(KafkaHeaders.OFFSET) long offset) {
        log.debug("Antifrode: evento {} da partizione {} offset {}", evento.getIdEvento(), partizione, offset);
        antifrodeService.analizza(ContrattoEventi.daAvro(evento));
    }
}
