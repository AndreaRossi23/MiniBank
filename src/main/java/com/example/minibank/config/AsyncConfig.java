package com.example.minibank.config;

import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.Map;

/**
 * Esecuzione asincrona (lezione 18): {@code @EnableAsync} attiva {@code @Async}.
 * <p>
 * Un pool di thread <b>dedicato</b> agli estratti conto: anche se ne arrivano mille, al massimo 4 vengono generati
 * insieme e gli altri aspettano in coda, senza togliere risorse al resto dell'applicazione (è un bulkhead, lezione 12).
 * <p>
 * Il {@link TaskDecorator} copia l'MDC nel thread del pool: così anche i log scritti in background
 * hanno il correlation id della richiesta che li ha originati (lezione 06).
 */
@Configuration
@EnableAsync
public class AsyncConfig {

    @Bean(name = "esecutoreEstratti")
    public ThreadPoolTaskExecutor esecutoreEstratti() {
        ThreadPoolTaskExecutor esecutore = new ThreadPoolTaskExecutor();
        esecutore.setCorePoolSize(2);
        esecutore.setMaxPoolSize(4);
        esecutore.setQueueCapacity(100);
        esecutore.setThreadNamePrefix("estratti-");
        esecutore.setTaskDecorator(copiaMdc());
        // Allo spegnimento dell'applicazione aspetta che gli estratti in corso finiscano
        esecutore.setWaitForTasksToCompleteOnShutdown(true);
        esecutore.setAwaitTerminationSeconds(30);
        return esecutore;
    }

    private static TaskDecorator copiaMdc() {
        return compito -> {
            Map<String, String> mdcDelChiamante = MDC.getCopyOfContextMap();
            return () -> {
                if (mdcDelChiamante != null) {
                    MDC.setContextMap(mdcDelChiamante);
                }
                try {
                    compito.run();
                } finally {
                    MDC.clear();
                }
            };
        };
    }
}
