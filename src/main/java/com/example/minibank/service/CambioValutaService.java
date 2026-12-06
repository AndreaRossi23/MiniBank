package com.example.minibank.service;

import com.example.minibank.client.ServizioEsternoException;
import com.example.minibank.client.ServizioEsternoTemporaneoException;
import com.example.minibank.client.cambi.TassiCambioClient;
import com.example.minibank.client.cambi.TassoCambio;
import com.example.minibank.exception.ErrorCode;
import com.example.minibank.exception.MiniBankException;
import com.example.minibank.service.dto.Conversione;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Convertitore di valuta dell'home banking (lezione 12): chiama il servizio esterno dei tassi
 * e calcola l'importo convertito.
 * <p>
 * Il client dichiarativo lancia le eccezioni di Spring ({@code HttpClientErrorException}, ...):
 * qui le traduciamo in eccezioni di MiniBank, distinguendo ciò che vale la pena riprovare.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CambioValutaService {

    private static final String SERVIZIO = "tassi di cambio";

    private final TassiCambioClient tassiCambioClient;

    @Retryable(includes = ServizioEsternoTemporaneoException.class,
            maxRetriesString = "${minibank.resilienza.tentativi}",
            delayString = "${minibank.resilienza.attesa-ms}",
            multiplier = 2,
            jitter = 20)
    public Conversione converti(String da, String a, BigDecimal importo) {
        TassoCambio tasso = tasso(da, a);
        BigDecimal convertito = importo.multiply(tasso.tasso()).setScale(2, RoundingMode.HALF_EVEN);
        return new Conversione(da, a, importo, tasso.tasso(), convertito, tasso.data());
    }

    private TassoCambio tasso(String da, String a) {
        if (da.equals(a)) {
            throw new MiniBankException(ErrorCode.VALUTA_NON_SUPPORTATA, da, a);
        }
        try {
            TassoCambio tasso = tassiCambioClient.tasso(da, a);
            if (tasso == null || tasso.tasso() == null) {
                throw new ServizioEsternoException(SERVIZIO);
            }
            return tasso;
        } catch (HttpClientErrorException.NotFound e) {
            // 404 dal servizio: la coppia di valute non esiste. È una risposta, non un guasto: niente retry.
            throw new MiniBankException(ErrorCode.VALUTA_NON_SUPPORTATA, da, a);
        } catch (HttpServerErrorException | ResourceAccessException e) {
            log.warn("Servizio tassi di cambio in errore ({}): si riprova", e.getClass().getSimpleName());
            throw new ServizioEsternoTemporaneoException(SERVIZIO);
        } catch (RestClientException e) {
            log.error("Risposta non valida dal servizio tassi di cambio", e);
            throw new ServizioEsternoException(SERVIZIO);
        }
    }
}
