package com.example.minibank.service;

import com.example.minibank.domain.Iban;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Assegna un IBAN nuovo a ogni conto aperto da MiniBank.
 * <p>
 * {@code @Component} è l'annotazione generica per "questo è un bean"; {@code @Service} e
 * {@code @Repository} sono sue specializzazioni che in più dicono a che livello appartiene la classe.
 */
@Component
public class GeneratoreIban {

    /** Codici fittizi di MiniBank: ABI (banca) e CAB (filiale). */
    private static final String ABI = "99999";
    private static final String CAB = "01600";

    private final AtomicLong progressivo = new AtomicLong();

    public Iban nuovoIban() {
        String numeroConto = "%012d".formatted(progressivo.incrementAndGet());
        return Iban.italiano('X', ABI, CAB, numeroConto);
    }
}
