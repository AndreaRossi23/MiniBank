package com.example.minibank.service;

import com.example.minibank.client.cambi.TassoCambio;
import com.example.minibank.exception.ErrorCode;
import com.example.minibank.exception.MiniBankException;
import com.example.minibank.service.dto.Conversione;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Convertitore di valuta dell'home banking (lezione 12).
 * <p>
 * Lezione 18: il recupero del tasso (servizio esterno, retry, cache) è in {@link TassiCambioService};
 * qui resta il calcolo. Ogni chiamata a {@code tassiCambioService.tasso(...)} passa dal proxy della cache.
 */
@Service
@RequiredArgsConstructor
public class CambioValutaService {

    private final TassiCambioService tassiCambioService;

    public Conversione converti(String da, String a, BigDecimal importo) {
        if (da.equals(a)) {
            throw new MiniBankException(ErrorCode.VALUTA_NON_SUPPORTATA, da, a);
        }
        TassoCambio tasso = tassiCambioService.tasso(da, a);
        BigDecimal convertito = importo.multiply(tasso.tasso()).setScale(2, RoundingMode.HALF_EVEN);
        return new Conversione(da, a, importo, tasso.tasso(), convertito, tasso.data());
    }
}
