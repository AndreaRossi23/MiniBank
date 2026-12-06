package com.example.minibank.client;

import com.example.minibank.exception.ErrorCode;
import com.example.minibank.exception.MiniBankException;

/**
 * Un servizio esterno non ha risposto come previsto. Per il client di MiniBank diventa un 503.
 * <p>
 * Lezione 12: distinguiamo due casi, perché vanno gestiti in modo diverso.
 * <ul>
 *   <li>{@link ServizioEsternoException}: errore <b>definitivo</b> (es. 400 dal servizio: la nostra richiesta è sbagliata).
 *       Riprovare non serve, fallirebbe identico.</li>
 *   <li>{@link ServizioEsternoTemporaneoException}: errore <b>transitorio</b> (timeout, 500, 503).
 *       Tra qualche istante potrebbe funzionare: ha senso riprovare.</li>
 * </ul>
 */
public class ServizioEsternoException extends MiniBankException {

    public ServizioEsternoException(String servizio) {
        super(ErrorCode.SERVIZIO_ESTERNO_NON_DISPONIBILE, servizio);
    }
}
