package com.example.minibank.monitoraggio;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.health.contributor.AbstractHealthIndicator;
import org.springframework.boot.health.contributor.Health;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Un controllo di salute <b>nostro</b> (lezione 23): la cartella dei flussi di accrediti (lezione 22) deve esistere
 * ed essere scrivibile, altrimenti gli accrediti in arrivo da file non vengono elaborati.
 * <p>
 * Il nome del bean senza "HealthIndicator" ({@code cartellaAccrediti}) è il nome del componente in
 * {@code /actuator/health} e nei gruppi (es. readiness). Spring Boot fornisce già quelli di PostgreSQL ({@code db}),
 * MongoDB ({@code mongo}), spazio su disco e altri.
 * <p>
 * Regola d'oro: un health check deve essere <b>veloce</b> e senza effetti collaterali. Viene chiamato spesso
 * (dal bilanciatore, da Kubernetes, dal monitoraggio).
 */
@Component
public class CartellaAccreditiHealthIndicator extends AbstractHealthIndicator {

    private final Path cartella;

    public CartellaAccreditiHealthIndicator(@Value("${minibank.accrediti.cartella}") Path cartella) {
        super("Controllo della cartella dei flussi di accrediti fallito");
        this.cartella = cartella;
    }

    @Override
    protected void doHealthCheck(Health.Builder stato) {
        Path assoluta = cartella.toAbsolutePath();
        if (Files.isDirectory(assoluta) && Files.isWritable(assoluta)) {
            stato.up().withDetail("cartella", assoluta.toString());
        } else {
            stato.down().withDetail("cartella", assoluta.toString())
                    .withDetail("problema", Files.exists(assoluta) ? "non scrivibile" : "non esiste");
        }
    }
}
