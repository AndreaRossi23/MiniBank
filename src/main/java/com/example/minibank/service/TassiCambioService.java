package com.example.minibank.service;

import com.example.minibank.client.ServizioEsternoException;
import com.example.minibank.client.ServizioEsternoTemporaneoException;
import com.example.minibank.client.cambi.TassiCambioClient;
import com.example.minibank.client.cambi.TassoCambio;
import com.example.minibank.config.CacheConfig;
import com.example.minibank.exception.ErrorCode;
import com.example.minibank.exception.MiniBankException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

/**
 * Tassi di cambio dal servizio esterno, con retry (lezione 12) e <b>cache</b> (lezione 18).
 * <p>
 * Lezione 18: questo codice era dentro {@code CambioValutaService}. Per far funzionare {@code @Cacheable} serve che il
 * metodo sia chiamato da un <b>altro</b> bean (passando dal proxy): da qui la classe dedicata.
 * <p>
 * Le eccezioni non finiscono in cache: se il servizio è giù, la chiamata successiva riprova davvero.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TassiCambioService {

    private static final String SERVIZIO = "tassi di cambio";

    private final TassiCambioClient tassiCambioClient;

    @Cacheable(cacheNames = CacheConfig.TASSI, key = "#da + '-' + #a")
    @Retryable(includes = ServizioEsternoTemporaneoException.class,
            maxRetriesString = "${minibank.resilienza.tentativi}",
            delayString = "${minibank.resilienza.attesa-ms}",
            multiplier = 2,
            jitter = 20)
    public TassoCambio tasso(String da, String a) {
        log.debug("Tasso {}→{} non in cache: chiamata al servizio esterno", da, a);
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
