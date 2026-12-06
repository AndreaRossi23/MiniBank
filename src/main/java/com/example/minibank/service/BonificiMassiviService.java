package com.example.minibank.service;

import com.example.minibank.exception.ErrorCode;
import com.example.minibank.exception.MiniBankException;
import com.example.minibank.service.dto.EsitoBonificiMassivi;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobExecutionAlreadyRunningException;
import org.springframework.batch.core.launch.JobInstanceAlreadyCompleteException;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * Avvio e stato del job dei bonifici massivi (lezione 19).
 * <p>
 * <b>Parametri del job</b>: Spring Batch riconosce un "job instance" dai suoi parametri <i>identificativi</i>.
 * Usiamo l'<b>hash SHA-256 del contenuto</b> del file: lo stesso file caricato due volte è la stessa istanza, e se
 * la prima esecuzione è terminata con successo Spring Batch rifiuta la seconda. Così un file non si paga due volte
 * (se invece la prima esecuzione è fallita, rilanciarla la fa <b>ripartire</b> da dove si era interrotta).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BonificiMassiviService {

    private final JobOperator jobOperator;
    private final JobRepository jobRepository;
    private final Job bonificiMassivi; // l'unico Job dell'applicazione: si inietta per tipo
    private final JdbcTemplate jdbcTemplate;

    @Value("${minibank.batch.cartella-file}")
    private Path cartellaFile;

    public EsitoBonificiMassivi avvia(MultipartFile file) {
        byte[] contenuto = contenuto(file);
        if (contenuto.length == 0) {
            throw new MiniBankException(ErrorCode.FILE_VUOTO);
        }
        String hash = sha256(contenuto);
        Path percorso = salva(hash, contenuto);
        JobParameters parametri = new JobParametersBuilder()
                .addString("hashFile", hash, true)                     // identifica il job instance
                .addString("file", percorso.toString(), false)          // serve allo step, non lo identifica
                .addString("nomeOriginale", String.valueOf(file.getOriginalFilename()), false)
                .toJobParameters();
        try {
            JobExecution esecuzione = jobOperator.start(bonificiMassivi, parametri);
            log.info("Avviato job bonifici massivi, esecuzione {}", esecuzione.getId());
            return esito(esecuzione);
        } catch (JobInstanceAlreadyCompleteException e) {
            throw new MiniBankException(ErrorCode.FILE_GIA_ELABORATO);
        } catch (JobExecutionAlreadyRunningException e) {
            throw new MiniBankException(ErrorCode.FILE_IN_ELABORAZIONE);
        } catch (Exception e) {
            throw new IllegalStateException("Avvio del job non riuscito", e);
        }
    }

    public EsitoBonificiMassivi stato(long idEsecuzione) {
        try {
            JobExecution esecuzione = jobRepository.getJobExecution(idEsecuzione);
            if (esecuzione == null) {
                throw new MiniBankException(ErrorCode.ESECUZIONE_NON_TROVATA, idEsecuzione);
            }
            return esito(esecuzione);
        } catch (EmptyResultDataAccessException e) {
            // Spring Batch 6 (repository JDBC) segnala un'esecuzione inesistente con un'eccezione, non con null
            throw new MiniBankException(ErrorCode.ESECUZIONE_NON_TROVATA, idEsecuzione);
        }
    }

    private EsitoBonificiMassivi esito(JobExecution esecuzione) {
        long letti = 0;
        long eseguiti = 0;
        long scartati = 0;
        for (StepExecution step : esecuzione.getStepExecutions()) {
            letti += step.getReadCount() + step.getReadSkipCount();
            eseguiti += step.getWriteCount();
            scartati += step.getSkipCount();
        }
        List<EsitoBonificiMassivi.Scarto> scarti = jdbcTemplate.query(
                "SELECT riga, motivo FROM scarti_bonifici WHERE job_execution_id = ? ORDER BY id",
                (rs, n) -> new EsitoBonificiMassivi.Scarto(rs.getString("riga"), rs.getString("motivo")),
                esecuzione.getId());
        return new EsitoBonificiMassivi(esecuzione.getId(), esecuzione.getStatus().name(),
                letti, eseguiti, scartati, scarti);
    }

    private static byte[] contenuto(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Path salva(String hash, byte[] contenuto) {
        try {
            Files.createDirectories(cartellaFile);
            Path percorso = cartellaFile.resolve(hash + ".csv");
            Files.write(percorso, contenuto);
            return percorso;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String sha256(byte[] contenuto) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contenuto));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
