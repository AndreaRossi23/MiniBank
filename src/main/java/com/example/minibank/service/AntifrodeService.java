package com.example.minibank.service;

import com.example.minibank.config.MiniBankProperties;
import com.example.minibank.eventi.BonificoEseguitoEvento;
import com.example.minibank.service.dto.Segnalazione;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * Le regole antifrode (lezione 20), applicate a ogni evento di bonifico ricevuto da Kafka.
 * <ul>
 *   <li><b>IMPORTO_ELEVATO</b>: un singolo bonifico sopra la soglia configurata;</li>
 *   <li><b>BONIFICI_RAVVICINATI</b>: troppi bonifici dallo stesso conto in pochi minuti (schema tipico di un conto compromesso).</li>
 * </ul>
 * <b>Idempotenza</b>: prima di tutto si registra l'id dell'evento. Se c'è già (stesso evento consegnato due volte),
 * l'inserimento non avviene e l'evento si ignora: niente segnalazioni doppie.
 * <p>
 * Qui si usa {@link JdbcTemplate} (SQL diretto) invece di JPA: per tabelle semplici di sola scrittura è più diretto,
 * e mostra che nello stesso progetto i due approcci convivono nella stessa transazione.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AntifrodeService {

    private final JdbcTemplate jdbcTemplate;
    private final MiniBankProperties properties;
    private final MeterRegistry metriche;

    @Transactional
    public void analizza(BonificoEseguitoEvento evento) {
        int nuovo = jdbcTemplate.update("""
                INSERT INTO bonifici_analizzati (id_evento, iban_ordinante, importo, data_ora)
                VALUES (?, ?, ?, ?) ON CONFLICT (id_evento) DO NOTHING""",
                evento.idEvento(), evento.ibanOrdinante(), evento.importo(), utc(evento.dataOra()));
        if (nuovo == 0) {
            log.info("Evento {} già analizzato: duplicato ignorato", evento.idEvento());
            return;
        }

        MiniBankProperties.Antifrode regole = properties.antifrode();
        if (evento.importo().compareTo(regole.sogliaImporto()) >= 0) {
            segnala(evento, "IMPORTO_ELEVATO");
        }
        Integer recenti = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM bonifici_analizzati
                WHERE iban_ordinante = ? AND data_ora > ?""", Integer.class,
                evento.ibanOrdinante(), utc(evento.dataOra().minus(regole.finestra())));
        if (recenti != null && recenti == regole.massimoBonificiNellaFinestra() + 1) {
            // "== +1": si segnala una volta sola, al primo bonifico che supera il limite
            segnala(evento, "BONIFICI_RAVVICINATI");
        }
    }

    public List<Segnalazione> segnalazioni() {
        return jdbcTemplate.query("""
                SELECT riferimento, iban_ordinante, importo, motivo, data_segnalazione
                FROM segnalazioni_antifrode ORDER BY id DESC LIMIT 100""",
                (rs, n) -> new Segnalazione(rs.getString("riferimento"), rs.getString("iban_ordinante"),
                        rs.getBigDecimal("importo"), rs.getString("motivo"),
                        rs.getTimestamp("data_segnalazione").toLocalDateTime()));
    }

    private void segnala(BonificoEseguitoEvento evento, String motivo) {
        jdbcTemplate.update("""
                INSERT INTO segnalazioni_antifrode (id_evento, riferimento, iban_ordinante, importo, motivo, data_segnalazione)
                VALUES (?, ?, ?, ?, ?, ?)""",
                evento.idEvento(), evento.riferimento(), evento.ibanOrdinante(), evento.importo(), motivo,
                Timestamp.valueOf(LocalDateTime.now()));
        log.warn("Segnalazione antifrode {} sul bonifico rif={}", motivo, evento.riferimento());
        // Lezione 23: un contatore per motivo (tag). In Grafana: segnalazioni all'ora, divise per motivo
        metriche.counter("minibank.antifrode.segnalazioni", "motivo", motivo).increment();
    }

    private static Timestamp utc(Instant istante) {
        return Timestamp.valueOf(LocalDateTime.ofInstant(istante, ZoneOffset.UTC));
    }
}
