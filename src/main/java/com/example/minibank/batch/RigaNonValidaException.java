package com.example.minibank.batch;

/** Una riga del file non rispetta il formato: si scarta e si prosegue. */
public class RigaNonValidaException extends RuntimeException {

    public RigaNonValidaException(String motivo) {
        super(motivo);
    }
}
