package com.example.minibank.config;

import com.example.minibank.domain.TipoProdotto;
import com.example.minibank.repository.ProdottoRepository;
import com.example.minibank.repository.model.ProdottoDocument;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Catalogo di partenza, caricato solo nei profili dev e docker e solo se la collection è vuota.
 * È l'equivalente per MongoDB della migrazione {@code R__dati_demo.sql} (lezione 10): MongoDB non ha
 * uno schema da migrare, i documenti si inseriscono dal codice.
 * <p>
 * Guarda le caratteristiche: ogni prodotto ha i suoi campi, ed è questo il motivo per cui il catalogo sta su MongoDB.
 */
@Slf4j
@Component
@Profile({"dev", "docker"})
@RequiredArgsConstructor
public class CatalogoIniziale implements CommandLineRunner {

    private final ProdottoRepository prodottoRepository;

    @Override
    public void run(String... args) {
        if (prodottoRepository.count() > 0) {
            return;
        }
        prodottoRepository.saveAll(List.of(
                prodotto("CONTO-BASE", "Conto Base", TipoProdotto.CONTO, "Conto corrente a canone zero", "0.00",
                        Map.of("cartaDebitoInclusa", true, "bonificiGratuitiMese", 10)),
                prodotto("CONTO-PLUS", "Conto Plus", TipoProdotto.CONTO, "Operazioni illimitate e assicurazione", "6.90",
                        Map.of("cartaDebitoInclusa", true, "bonificiGratuitiMese", "illimitati", "assicurazioneFurto", true)),
                prodotto("CARTA-CLASSIC", "Carta Classic", TipoProdotto.CARTA, "Carta di credito per tutti i giorni", "2.00",
                        Map.of("circuito", "VISA", "plafondMensile", 1500, "contactless", true)),
                prodotto("CARTA-GOLD", "Carta Gold", TipoProdotto.CARTA, "Plafond elevato e servizi premium", "8.00",
                        Map.of("circuito", "MASTERCARD", "plafondMensile", 5000, "contactless", true, "loungeAeroporti", 4)),
                prodotto("MUTUO-CASA", "Mutuo Prima Casa", TipoProdotto.MUTUO, "Mutuo a tasso fisso per l'acquisto della prima casa", "0.00",
                        Map.of("tasso", "FISSO", "taeg", 3.15, "durataMassimaAnni", 30, "percentualeFinanziabile", 80)),
                prodotto("INVEST-PRUDENTE", "Fondo Prudente", TipoProdotto.INVESTIMENTO, "Fondo obbligazionario a basso rischio", "1.50",
                        Map.of("profiloRischio", "BASSO", "orizzonteAnni", 3, "commissioneGestionePct", 0.9))
        ));
        log.info("Catalogo prodotti iniziale caricato: {} prodotti", prodottoRepository.count());
    }

    private static ProdottoDocument prodotto(String codice, String nome, TipoProdotto tipo, String descrizione,
                                             String canone, Map<String, Object> caratteristiche) {
        ProdottoDocument prodotto = new ProdottoDocument();
        prodotto.setCodice(codice);
        prodotto.setNome(nome);
        prodotto.setTipo(tipo);
        prodotto.setDescrizione(descrizione);
        prodotto.setCanoneMensile(new BigDecimal(canone));
        prodotto.setCaratteristiche(caratteristiche);
        return prodotto;
    }
}
