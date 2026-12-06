package com.example.minibank.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Attiva i job pianificati ({@code @Scheduled}), lezione 18.
 * <p>
 * Si possono spegnere con {@code minibank.scheduling.abilitato=false}: nei test (un job che parte da solo renderebbe
 * i test imprevedibili) e nelle istanze che non devono eseguirli.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "minibank.scheduling.abilitato", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
