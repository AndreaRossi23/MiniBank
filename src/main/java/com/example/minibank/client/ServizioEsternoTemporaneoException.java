package com.example.minibank.client;

/** Errore transitorio di un servizio esterno (timeout, 5xx): l'unico caso in cui facciamo retry. */
public class ServizioEsternoTemporaneoException extends ServizioEsternoException {

    public ServizioEsternoTemporaneoException(String servizio) {
        super(servizio);
    }
}
