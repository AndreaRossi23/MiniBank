package com.example.minibank.domain;

import lombok.Getter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Un conto corrente. A differenza di {@link Importo} e {@link Iban} ha uno <b>stato che cambia</b>
 * (il saldo), quindi è una classe e non un record.
 * <p>
 * Le regole stanno <b>dentro</b> l'oggetto: non esiste un modo per portare il saldo sotto zero,
 * perché l'unico modo per toglierci soldi è {@link #addebita}, che controlla prima.
 * {@code @Getter} di Lombok genera i getter; i setter non ci sono apposta.
 */
@Getter
public class Conto {

    private final Iban iban;
    private final String intestatario;
    private Importo saldo = Importo.ZERO;
    private final List<Movimento> movimenti = new ArrayList<>();

    public Conto(Iban iban, String intestatario) {
        this.iban = Objects.requireNonNull(iban);
        this.intestatario = Objects.requireNonNull(intestatario);
    }

    public void accredita(Importo importo, String causale) {
        verificaPositivo(importo);
        saldo = saldo.piu(importo);
        registra(TipoMovimento.ACCREDITO, importo, causale);
    }

    public void addebita(Importo importo, String causale) {
        verificaPositivo(importo);
        if (importo.isMaggioreDi(saldo)) {
            throw new SaldoInsufficienteException(iban, saldo, importo);
        }
        saldo = saldo.meno(importo);
        registra(TipoMovimento.ADDEBITO, importo, causale);
    }

    /** Vista in sola lettura: dall'esterno si possono leggere i movimenti, non aggiungerne. */
    public List<Movimento> getMovimenti() {
        return Collections.unmodifiableList(movimenti);
    }

    private void registra(TipoMovimento tipo, Importo importo, String causale) {
        movimenti.add(new Movimento(tipo, importo, causale, LocalDateTime.now()));
    }

    private static void verificaPositivo(Importo importo) {
        if (importo.isZero()) {
            throw new IllegalArgumentException("L'importo di un movimento deve essere maggiore di zero");
        }
    }
}
