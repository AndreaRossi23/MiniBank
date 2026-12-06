package com.example.minibank.domain;

/** Chi può fare cosa in MiniBank (lezione 14). */
public enum Ruolo {
    /** Cliente dell'home banking: vede e opera solo sui propri conti. */
    CLIENTE,
    /** Dipendente della banca: gestisce anagrafica, catalogo e operazioni di sportello. */
    OPERATORE
}
