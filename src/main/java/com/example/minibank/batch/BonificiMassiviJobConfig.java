package com.example.minibank.batch;

import com.example.minibank.domain.SaldoInsufficienteException;
import com.example.minibank.exception.MiniBankException;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.item.file.FlatFileItemReader;
import org.springframework.batch.infrastructure.item.file.FlatFileParseException;
import org.springframework.batch.infrastructure.item.file.builder.FlatFileItemReaderBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.batch.autoconfigure.BatchTaskExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Il job dei <b>bonifici massivi</b> (lezione 19): un file CSV → tanti bonifici.
 * <pre>
 *   Job "bonificiMassivi"
 *    └─ Step "esecuzioneBonifici"   (chunk da 10)
 *         reader:    FlatFileItemReader      riga CSV → RigaBonifico
 *         processor: ValidazioneRigaProcessor RigaBonifico → BonificoDaEseguire (o scarto)
 *         writer:    EsecuzioneBonificiWriter esegue i bonifici del chunk in una transazione
 * </pre>
 * <b>Fault tolerance</b>: le righe sbagliate non fermano il job, vengono scartate (fino a {@code skipLimit})
 * e registrate da {@link RegistroScarti}. Spring Batch salva lo stato nelle tabelle {@code BATCH_*}: un job
 * interrotto può ripartire dall'ultimo chunk confermato, e un file già elaborato con successo non si rielabora.
 */
@Configuration
public class BonificiMassiviJobConfig {

    public static final String JOB = "bonificiMassivi";
    private static final int DIMENSIONE_CHUNK = 10;

    /**
     * {@code @StepScope}: il bean nasce quando parte lo step, così può leggere i parametri del job
     * (qui il percorso del file) con l'espressione {@code #{jobParameters['file']}}.
     */
    @Bean
    @StepScope
    public FlatFileItemReader<RigaBonifico> lettoreFileBonifici(@Value("#{jobParameters['file']}") String percorso) {
        return new FlatFileItemReaderBuilder<RigaBonifico>()
                .name("lettoreFileBonifici")
                .resource(new FileSystemResource(percorso))
                .linesToSkip(1)                      // intestazione
                .delimited().delimiter(";")
                .names("ibanOrdinante", "ibanBeneficiario", "importo", "causale")
                .targetType(RigaBonifico.class)      // i record si popolano dal costruttore
                .build();
    }

    @Bean
    @StepScope
    public RegistroScarti registroScarti(JdbcTemplate jdbcTemplate, PlatformTransactionManager transactionManager,
                                         @Value("#{stepExecution.jobExecutionId}") Long jobExecutionId) {
        return new RegistroScarti(jdbcTemplate, transactionManager, jobExecutionId);
    }

    @Bean
    public Step esecuzioneBonifici(JobRepository jobRepository, PlatformTransactionManager transactionManager,
                                   FlatFileItemReader<RigaBonifico> lettoreFileBonifici,
                                   ValidazioneRigaProcessor validazione, EsecuzioneBonificiWriter writer,
                                   RegistroScarti registroScarti) {
        return new StepBuilder("esecuzioneBonifici", jobRepository)
                .<RigaBonifico, BonificoDaEseguire>chunk(DIMENSIONE_CHUNK)
                .transactionManager(transactionManager)
                .reader(lettoreFileBonifici)
                .processor(validazione)
                .writer(writer)
                .faultTolerant()
                .skip(FlatFileParseException.class)        // riga con colonne sbagliate
                .skip(RigaNonValidaException.class)        // dati non validi
                .skip(SaldoInsufficienteException.class)   // regola di dominio (lezione 00)
                .skip(MiniBankException.class)             // conto inesistente, massimale, ...
                .skipLimit(1000)                           // oltre, il file è sbagliato: il job fallisce
                .listener(registroScarti)
                .build();
    }

    @Bean
    public Job bonificiMassivi(JobRepository jobRepository, Step esecuzioneBonifici) {
        return new JobBuilder(JOB, jobRepository).start(esecuzioneBonifici).build();
    }

    /**
     * I job partono in un thread separato: la richiesta HTTP risponde subito 202 con l'id dell'esecuzione
     * (stesso schema dell'estratto conto della lezione 18).
     */
    @Bean
    @BatchTaskExecutor
    public TaskExecutor esecutoreJob() {
        SimpleAsyncTaskExecutor esecutore = new SimpleAsyncTaskExecutor("batch-");
        esecutore.setConcurrencyLimit(2);
        return esecutore;
    }
}
