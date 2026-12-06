package com.example.minibank.job;

import com.example.minibank.service.CanoneMensileService;
import com.example.minibank.support.ProprietaDiTest;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.time.ZoneId;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Il job in sé è solo "che giorno è? lancia il servizio": la logica è testata nel servizio.
 * Un metodo {@code @Scheduled} è un metodo normale: si testa chiamandolo, senza aspettare il cron.
 */
class CanoneMensileJobTest {

    @Test
    void addebitaIlCanoneDelMeseCorrenteNelFusoConfigurato() {
        CanoneMensileService servizio = mock(CanoneMensileService.class);

        new CanoneMensileJob(servizio, ProprietaDiTest.predefinite()).esegui();

        verify(servizio).addebitaCanoni(YearMonth.now(ZoneId.of("Europe/Rome")));
    }
}
