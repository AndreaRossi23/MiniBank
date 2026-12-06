package com.example.minibank.batch;

import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.listener.SkipListener;
import org.springframework.batch.infrastructure.item.file.FlatFileParseException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;

/**
 * Registra ogni riga scartata con il motivo (lezione 19), nella tabella {@code scarti_bonifici}.
 * <p>
 * Un {@link SkipListener} viene avvisato da Spring Batch per ogni elemento saltato in lettura, elaborazione o scrittura.
 * È creato per ogni esecuzione dello step ({@code @StepScope} nella configurazione), così conosce l'id dell'esecuzione.
 * Il messaggio dell'eccezione può contenere dati del conto: nel registro va solo il motivo, nei log solo il conteggio.
 * <p>
 * <b>Attenzione alle transazioni</b>: quando un bonifico del chunk fallisce, Spring Batch annulla (rollback) la transazione
 * del chunk e la rielabora elemento per elemento. Se lo scarto fosse scritto nella stessa transazione, il rollback lo
 * cancellerebbe insieme al resto. Per questo il registro scrive in una transazione <b>nuova e indipendente</b>
 * ({@code PROPAGATION_REQUIRES_NEW}): lo scarto resta, qualunque cosa succeda al chunk.
 */
@Slf4j
public class RegistroScarti implements SkipListener<RigaBonifico, BonificoDaEseguire> {

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate nuovaTransazione;
    private final Long jobExecutionId;

    public RegistroScarti(JdbcTemplate jdbcTemplate, PlatformTransactionManager transactionManager, Long jobExecutionId) {
        this.jdbcTemplate = jdbcTemplate;
        this.nuovaTransazione = new TransactionTemplate(transactionManager);
        this.nuovaTransazione.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.jobExecutionId = jobExecutionId;
    }

    @Override
    public void onSkipInRead(Throwable errore) {
        String riga = errore instanceof FlatFileParseException parse ? parse.getInput() : null;
        registra(riga, "riga illeggibile (numero di colonne errato)");
    }

    @Override
    public void onSkipInProcess(RigaBonifico riga, Throwable errore) {
        registra(riga.comeTesto(), errore.getMessage());
    }

    @Override
    public void onSkipInWrite(BonificoDaEseguire bonifico, Throwable errore) {
        registra(bonifico.riga().comeTesto(), motivoDelBonificoRifiutato(errore));
    }

    private static String motivoDelBonificoRifiutato(Throwable errore) {
        return switch (errore.getClass().getSimpleName()) {
            case "SaldoInsufficienteException" -> "saldo insufficiente";
            default -> errore.getMessage(); // MiniBankException: messaggio già pensato per l'utente
        };
    }

    private void registra(String riga, String motivo) {
        nuovaTransazione.executeWithoutResult(stato -> jdbcTemplate.update(
                "INSERT INTO scarti_bonifici (job_execution_id, riga, motivo, data_scarto) VALUES (?, ?, ?, ?)",
                jobExecutionId, riga, motivo, LocalDateTime.now()));
        log.warn("Riga scartata nell'esecuzione {}: {}", jobExecutionId, motivo);
    }
}
