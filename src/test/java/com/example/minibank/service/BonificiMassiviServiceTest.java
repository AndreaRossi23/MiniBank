package com.example.minibank.service;

import com.example.minibank.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.launch.JobExecutionAlreadyRunningException;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** I casi difficili da riprodurre con un job vero: file in elaborazione proprio ora, avvio fallito. */
@ExtendWith(MockitoExtension.class)
class BonificiMassiviServiceTest {

    @Mock
    private JobOperator jobOperator;

    @Mock
    private JobRepository jobRepository;

    @Mock
    private Job job;

    @Mock
    private JdbcTemplate jdbcTemplate;

    @TempDir
    private Path cartella;

    private BonificiMassiviService servizio;
    private final MockMultipartFile file = new MockMultipartFile("file", "f.csv", "text/csv", "intestazione\n".getBytes());

    @BeforeEach
    void setUp() {
        servizio = new BonificiMassiviService(jobOperator, jobRepository, job, jdbcTemplate);
        ReflectionTestUtils.setField(servizio, "cartellaFile", cartella);
    }

    @Test
    void fileGiaInElaborazione() throws Exception {
        when(jobOperator.start(any(Job.class), any())).thenThrow(new JobExecutionAlreadyRunningException("in corso"));

        assertThatThrownBy(() -> servizio.avvia(file))
                .extracting("errorCode").isEqualTo(ErrorCode.FILE_IN_ELABORAZIONE);
    }

    @Test
    void erroreImprevistoAllAvvio() throws Exception {
        when(jobOperator.start(any(Job.class), any())).thenThrow(new IllegalArgumentException("parametri"));

        assertThatThrownBy(() -> servizio.avvia(file)).isInstanceOf(IllegalStateException.class);
    }
}
