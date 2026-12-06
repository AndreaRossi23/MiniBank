package com.example.minibank.repository;

import com.example.minibank.domain.Conto;
import com.example.minibank.domain.Iban;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * {@code @Repository} registra la classe come <b>bean</b>: Spring la crea una sola volta
 * e la passa a chi la dichiara nel costruttore.
 * <p>
 * Per ora i conti stanno in una mappa in memoria (si perdono al riavvio). Nella lezione 09
 * i conti diventeranno tabelle su PostgreSQL con relazioni verso clienti e movimenti.
 */
@Repository
public class ContoRepository {

    private final Map<Iban, Conto> conti = new ConcurrentHashMap<>();

    public Conto save(Conto conto) {
        conti.put(conto.getIban(), conto);
        return conto;
    }

    /** Optional dice esplicitamente "potrebbe non esserci": niente null da controllare a mano. */
    public Optional<Conto> findByIban(Iban iban) {
        return Optional.ofNullable(conti.get(iban));
    }

    public List<Conto> findAll() {
        return List.copyOf(conti.values());
    }
}
