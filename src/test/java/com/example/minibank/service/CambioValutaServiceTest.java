package com.example.minibank.service;

import com.example.minibank.client.ServizioEsternoException;
import com.example.minibank.client.ServizioEsternoTemporaneoException;
import com.example.minibank.client.cambi.TassiCambioClient;
import com.example.minibank.client.cambi.TassoCambio;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * I casi difficili da provocare via HTTP (risposta vuota, errore imprevisto) si coprono con un unit test.
 * Qui non c'è il proxy di Spring, quindi niente retry: si verifica solo la traduzione degli errori.
 */
@ExtendWith(MockitoExtension.class)
class CambioValutaServiceTest {

    @Mock
    private TassiCambioClient tassiCambioClient;

    @InjectMocks
    private CambioValutaService cambioValutaService;

    @Test
    void arrotondaAlCentesimoConHalfEven() {
        when(tassiCambioClient.tasso("EUR", "JPY"))
                .thenReturn(new TassoCambio("EUR", "JPY", new BigDecimal("162.355"), LocalDate.of(2026, 12, 5)));

        assertThat(cambioValutaService.converti("EUR", "JPY", new BigDecimal("1")).importoConvertito())
                .isEqualByComparingTo("162.36");
    }

    @Test
    void rispostaSenzaTassoEUnErroreDefinitivo() {
        when(tassiCambioClient.tasso("EUR", "USD")).thenReturn(new TassoCambio("EUR", "USD", null, null));

        assertThatThrownBy(() -> cambioValutaService.converti("EUR", "USD", BigDecimal.TEN))
                .isExactlyInstanceOf(ServizioEsternoException.class);
    }

    @Test
    void timeoutEUnErroreTemporaneo() {
        when(tassiCambioClient.tasso("EUR", "USD")).thenThrow(new ResourceAccessException("Read timed out"));

        assertThatThrownBy(() -> cambioValutaService.converti("EUR", "USD", BigDecimal.TEN))
                .isInstanceOf(ServizioEsternoTemporaneoException.class);
    }

    @Test
    void rispostaIlleggibileEUnErroreDefinitivo() {
        when(tassiCambioClient.tasso("EUR", "USD")).thenThrow(new RestClientException("JSON non valido"));

        assertThatThrownBy(() -> cambioValutaService.converti("EUR", "USD", BigDecimal.TEN))
                .isExactlyInstanceOf(ServizioEsternoException.class);
    }
}
