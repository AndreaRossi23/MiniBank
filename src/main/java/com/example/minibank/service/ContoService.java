package com.example.minibank.service;

import com.example.minibank.domain.Conto;
import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;
import com.example.minibank.repository.ContoRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

/**
 * <b>Dependency Injection via costruttore.</b>
 * <p>
 * Il service dichiara le sue dipendenze come campi {@code final}; {@code @RequiredArgsConstructor}
 * di Lombok genera il costruttore e Spring gli passa i bean giusti. Nessun {@code new}:
 * è l'<b>Inversion of Control</b>, il "controllo" di creare gli oggetti passa a Spring.
 * <p>
 * Vantaggio concreto: nei test si può passare un repository finto (lezione 07) senza toccare questa classe.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ContoService {

    private final ContoRepository contoRepository;
    private final GeneratoreIban generatoreIban;

    public Conto apriConto(String intestatario, Importo depositoIniziale) {
        Conto conto = new Conto(generatoreIban.nuovoIban(), intestatario);
        if (!depositoIniziale.isZero()) {
            conto.accredita(depositoIniziale, "Deposito iniziale");
        }
        log.info("Aperto conto {} per {}", conto.getIban(), intestatario);
        return contoRepository.save(conto);
    }

    public Conto trova(Iban iban) {
        return contoRepository.findByIban(iban)
                .orElseThrow(() -> new IllegalArgumentException("Conto inesistente: " + iban));
    }

    /**
     * Il bonifico tra due conti MiniBank: prima l'addebito (che può fallire per saldo
     * insufficiente), poi l'accredito. Nella lezione 09 renderemo l'operazione
     * <b>transazionale</b>: o vanno a buon fine entrambi i passi, o nessuno.
     */
    public void bonifico(Iban ordinante, Iban beneficiario, Importo importo, String causale) {
        Conto da = trova(ordinante);
        Conto a = trova(beneficiario);
        da.addebita(importo, "Bonifico a " + a.getIntestatario() + " - " + causale);
        a.accredita(importo, "Bonifico da " + da.getIntestatario() + " - " + causale);
        log.info("Bonifico di {} da {} a {}", importo, ordinante, beneficiario);
    }

    /** Stream API: ordina i conti per saldo decrescente. */
    public List<Conto> contiPerSaldo() {
        return contoRepository.findAll().stream()
                .sorted(Comparator.comparing(Conto::getSaldo).reversed())
                .toList();
    }
}
