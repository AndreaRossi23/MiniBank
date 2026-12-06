package com.example.minibank.job;

import com.example.minibank.config.MiniBankProperties;
import com.example.minibank.service.CanoneMensileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.time.ZoneId;

/**
 * Job pianificato (lezione 18): il primo di ogni mese addebita il canone a tutti i conti.
 * <p>
 * {@code @Scheduled(cron = ...)}: sintassi cron di Spring a 6 campi, {@code secondi minuti ore giorno mese giorno-settimana}.
 * {@code "0 0 6 1 * *"} = alle 06:00:00 del giorno 1 di ogni mese. Il fuso orario va indicato: in un container
 * il server di solito è in UTC.
 * <p>
 * <b>Attenzione con più istanze</b>: se MiniBank gira su 3 container, il job parte 3 volte. Qui l'idempotenza evita
 * i doppi addebiti, ma il modo corretto è un lock distribuito (es. la libreria ShedLock) o un solo "scheduler".
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CanoneMensileJob {

    private final CanoneMensileService canoneMensileService;
    private final MiniBankProperties properties;

    @Scheduled(cron = "${minibank.canone.cron}", zone = "${minibank.canone.zona}")
    public void esegui() {
        YearMonth mese = YearMonth.now(ZoneId.of(properties.canone().zona()));
        log.info("Job canone mensile avviato per {}", mese);
        canoneMensileService.addebitaCanoni(mese);
    }
}
