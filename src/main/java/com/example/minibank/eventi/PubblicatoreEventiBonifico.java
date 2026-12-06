package com.example.minibank.eventi;

import com.example.minibank.eventi.avro.BonificoEseguito;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Pubblica su Kafka gli eventi dei bonifici (lezione 20).
 * <p>
 * {@code BonificoService} non conosce Kafka: pubblica un evento applicativo di Spring (come l'estratto conto della
 * lezione 18) e questo componente lo inoltra su Kafka <b>dopo il commit</b>. Se il bonifico va in rollback, l'evento
 * non parte: non si annuncia un bonifico che non è avvenuto.
 * <p>
 * <b>Chiave del messaggio = IBAN dell'ordinante</b>: Kafka manda nella stessa partizione tutti i messaggi con la stessa chiave,
 * e dentro una partizione l'ordine è garantito. Così i bonifici di un conto arrivano in ordine all'antifrode.
 * <p>
 * Limite da conoscere: se l'applicazione si spegne tra il commit e l'invio, l'evento si perde. In produzione si usa il
 * pattern <b>Transactional Outbox</b> (l'evento si salva nel database con il bonifico, e un processo lo pubblica dopo).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PubblicatoreEventiBonifico {

    private final KafkaTemplate<String, BonificoEseguito> kafkaTemplate;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void pubblica(BonificoEseguitoEvento evento) {
        // Lezione 21: su Kafka va il CONTRATTO Avro, non il record interno
        kafkaTemplate.send(KafkaConfig.TOPIC_BONIFICI, evento.ibanOrdinante(), ContrattoEventi.versoAvro(evento))
                .whenComplete((risultato, errore) -> {
                    if (errore != null) {
                        log.error("Evento {} NON pubblicato su Kafka", evento.idEvento(), errore);
                    } else {
                        log.debug("Evento {} pubblicato: partizione {} offset {}", evento.idEvento(),
                                risultato.getRecordMetadata().partition(), risultato.getRecordMetadata().offset());
                    }
                });
    }
}
