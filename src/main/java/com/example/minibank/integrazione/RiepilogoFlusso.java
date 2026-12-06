package com.example.minibank.integrazione;

import org.apache.camel.AggregationStrategy;
import org.apache.camel.Exchange;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Il riepilogo di un flusso di accrediti: quanti registrati, quanti già presenti, quali scartati e perché (lezione 22).
 * <p>
 * Lo costruisce lo <b>Splitter</b> di Camel: ogni accredito è elaborato da solo, poi il suo esito viene "aggregato" qui
 * ({@link Aggregatore}). È il pattern <i>Splitter + Aggregator</i> degli Enterprise Integration Patterns.
 */
public class RiepilogoFlusso {

    private int registrati;
    private int giaRegistrati;
    private final List<EsitoAccredito> scarti = new ArrayList<>();

    public void aggiungi(EsitoAccredito esito) {
        switch (esito.stato()) {
            case REGISTRATO -> registrati++;
            case GIA_REGISTRATO -> giaRegistrati++;
            case SCARTATO -> scarti.add(esito);
        }
    }

    public int getRegistrati() {
        return registrati;
    }

    public int getGiaRegistrati() {
        return giaRegistrati;
    }

    public List<EsitoAccredito> getScarti() {
        return scarti;
    }

    /** Gli scarti in formato CSV, da restituire alla banca mittente. */
    public String scartiCsv() {
        return scarti.stream()
                .map(s -> s.riferimento() + ";" + s.motivo().replace(';', ','))
                .collect(Collectors.joining("\n", "riferimento;motivo\n", "\n"));
    }

    @Override
    public String toString() {
        return "registrati=" + registrati + ", già registrati=" + giaRegistrati + ", scartati=" + scarti.size();
    }

    /** Unisce l'esito di ogni accredito (il body della singola parte) nel riepilogo. */
    public static class Aggregatore implements AggregationStrategy {

        @Override
        public Exchange aggregate(Exchange finora, Exchange parte) {
            Exchange risultato = finora == null ? parte : finora;
            RiepilogoFlusso riepilogo = finora == null ? new RiepilogoFlusso() : finora.getMessage().getBody(RiepilogoFlusso.class);
            riepilogo.aggiungi(parte.getMessage().getBody(EsitoAccredito.class));
            risultato.getMessage().setBody(riepilogo);
            return risultato;
        }
    }
}
