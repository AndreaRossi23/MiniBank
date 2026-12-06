package com.example.minibank.service;

import com.example.minibank.controller.model.ClienteRequest;
import com.example.minibank.controller.model.ClienteResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Anagrafica dei clienti di MiniBank.
 * <p>
 * <b>Lezione 01:</b> i clienti sono salvati in una mappa in memoria e si perdono a ogni riavvio.
 * Nella lezione 02 la mappa sarà sostituita da PostgreSQL, senza cambiare il controller.
 */
@Slf4j
@Service
public class ClienteService {

    /** ConcurrentHashMap: più richieste HTTP possono arrivare in parallelo. */
    private final Map<Long, ClienteResponse> clienti = new ConcurrentHashMap<>();
    private final AtomicLong sequenza = new AtomicLong();

    public ClienteResponse registra(ClienteRequest request) {
        long id = sequenza.incrementAndGet();
        ClienteResponse cliente = new ClienteResponse(id, request.nome(), request.cognome(),
                request.codiceFiscale(), request.email(), request.dataNascita(), LocalDate.now());
        clienti.put(id, cliente);
        log.info("Registrato cliente con id {}", id);
        return cliente;
    }

    public List<ClienteResponse> elenco() {
        return clienti.values().stream()
                .sorted(Comparator.comparing(ClienteResponse::id))
                .toList();
    }

    /** Optional: sarà il controller a decidere che "assente" significa HTTP 404. */
    public Optional<ClienteResponse> trova(Long id) {
        return Optional.ofNullable(clienti.get(id));
    }

    /** Esercizio della lezione: ricerca per (parte del) cognome, senza distinguere maiuscole. */
    public List<ClienteResponse> cercaPerCognome(String cognome) {
        return elenco().stream()
                .filter(cliente -> cliente.cognome().toLowerCase().contains(cognome.toLowerCase()))
                .toList();
    }
}
