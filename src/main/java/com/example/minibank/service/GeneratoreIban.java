package com.example.minibank.service;

import com.example.minibank.config.MiniBankProperties;
import com.example.minibank.domain.Iban;
import org.springframework.stereotype.Component;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Assegna un IBAN nuovo a ogni conto aperto da MiniBank.
 * <p>
 * <b>Lezione 08:</b> ABI e CAB arrivano dalla configurazione ({@code minibank.banca.*}).
 * <b>Lezione 09:</b> con i conti su database, il contatore in memoria della lezione 00 non basta più:
 * a ogni riavvio ripartirebbe da 1 e genererebbe IBAN già esistenti. Il numero di conto ora è casuale
 * e {@code ContoService} verifica sul database che l'IBAN non sia già usato.
 */
@Component
public class GeneratoreIban {

    private final String abi;
    private final String cab;

    public GeneratoreIban(MiniBankProperties properties) {
        this.abi = properties.banca().abi();
        this.cab = properties.banca().cab();
    }

    public Iban nuovoIban() {
        long numero = ThreadLocalRandom.current().nextLong(1, 1_000_000_000_000L);
        return Iban.italiano('X', abi, cab, "%012d".formatted(numero));
    }
}
