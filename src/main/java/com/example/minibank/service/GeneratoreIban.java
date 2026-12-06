package com.example.minibank.service;

import com.example.minibank.config.MiniBankProperties;
import com.example.minibank.domain.Iban;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Assegna un IBAN nuovo a ogni conto aperto da MiniBank.
 * <p>
 * {@code @Component} è l'annotazione generica per "questo è un bean"; {@code @Service} e
 * {@code @Repository} sono sue specializzazioni che in più dicono a che livello appartiene la classe.
 * <p>
 * <b>Lezione 08:</b> ABI e CAB non sono più costanti nel codice ma configurazione
 * ({@code minibank.banca.*}): la stessa applicazione può girare per banche o filiali diverse.
 */
@Component
public class GeneratoreIban {

    private final String abi;
    private final String cab;
    private final AtomicLong progressivo = new AtomicLong();

    public GeneratoreIban(MiniBankProperties properties) {
        this.abi = properties.banca().abi();
        this.cab = properties.banca().cab();
    }

    public Iban nuovoIban() {
        String numeroConto = "%012d".formatted(progressivo.incrementAndGet());
        return Iban.italiano('X', abi, cab, numeroConto);
    }
}
