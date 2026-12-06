package com.example.minibank.monitoraggio;

import com.example.minibank.eventi.BonificoEseguitoEvento;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Metriche di <b>business</b> dei bonifici (lezione 23), esposte su {@code /actuator/prometheus}.
 * <p>
 * Le metriche tecniche (richieste HTTP, JVM, pool di connessioni, Kafka...) le registra Spring Boot da solo.
 * Quelle che dicono se <i>la banca</i> sta funzionando le aggiungiamo noi: quanti bonifici al minuto, per che importi.
 * <p>
 * Nessuna modifica al {@code BonificoService}: si ascolta lo stesso evento della lezione 20, dopo il commit.
 * <ul>
 *   <li>{@link Counter}: un numero che cresce soltanto (Prometheus ne calcola la velocità: bonifici/minuto);</li>
 *   <li>{@link DistributionSummary}: conteggio, somma e massimo di valori (qui gli importi), con istogramma opzionale.</li>
 * </ul>
 * Nomi con il punto ({@code minibank.bonifici.eseguiti}): Micrometer li traduce nel formato di ogni sistema
 * (in Prometheus {@code minibank_bonifici_eseguiti_total}).
 */
@Component
public class MetricheBonifici {

    private final Counter eseguiti;
    private final DistributionSummary importi;

    public MetricheBonifici(MeterRegistry registry) {
        this.eseguiti = Counter.builder("minibank.bonifici.eseguiti")
                .description("Bonifici eseguiti con successo")
                .register(registry);
        this.importi = DistributionSummary.builder("minibank.bonifici.importo")
                .description("Importo dei bonifici eseguiti")
                .baseUnit("euro")
                .serviceLevelObjectives(100, 1_000, 10_000, 50_000)   // fasce di importo per l'istogramma
                .register(registry);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void bonificoEseguito(BonificoEseguitoEvento evento) {
        eseguiti.increment();
        importi.record(evento.importo().doubleValue());
    }
}
