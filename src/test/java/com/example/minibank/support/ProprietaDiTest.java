package com.example.minibank.support;

import com.example.minibank.config.MiniBankProperties;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.util.List;

/**
 * La configurazione di MiniBank per gli unit test, costruita in un punto solo.
 * <p>
 * {@code MiniBankProperties} è un record: ogni nuova sezione di configurazione aggiunge un parametro al costruttore.
 * Centralizzarlo qui evita di modificare ogni test a ogni lezione (refactoring della lezione 18).
 */
public final class ProprietaDiTest {

    private ProprietaDiTest() {
    }

    public static MiniBankProperties predefinite() {
        return conMassimaleBonifico(new BigDecimal("50000.00"));
    }

    public static MiniBankProperties conMassimaleBonifico(BigDecimal massimale) {
        return new MiniBankProperties(
                new MiniBankProperties.Banca("MiniBank", "99999", "01600"),
                new MiniBankProperties.Clienti(18),
                new MiniBankProperties.Bonifici(massimale),
                new MiniBankProperties.Antiriciclaggio(URI.create("http://localhost:1080")),
                new MiniBankProperties.Resilienza(2, 10),
                new MiniBankProperties.Jwt("non-usata-negli-unit-test", "minibank", Duration.ofMinutes(15)),
                new MiniBankProperties.Sso("http://sso.test", URI.create("http://sso.test/certs"), "minibank-api"),
                new MiniBankProperties.Cors(List.of()),
                new MiniBankProperties.Cache(Duration.ofMinutes(10), Duration.ofHours(1)),
                new MiniBankProperties.Canone(new BigDecimal("2.00"), "0 0 6 1 * *", "Europe/Rome"),
                new MiniBankProperties.Estratti(Duration.ZERO),
                new MiniBankProperties.Antifrode(new BigDecimal("10000.00"), 3, Duration.ofMinutes(1)));
    }
}
