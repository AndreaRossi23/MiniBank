package com.example.minibank.service;

import com.example.minibank.config.MiniBankProperties;
import com.example.minibank.repository.MovimentoRepository;
import com.example.minibank.repository.RichiestaEstrattoRepository;
import com.example.minibank.repository.model.MovimentoEntity;
import com.example.minibank.repository.model.RichiestaEstrattoEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.YearMonth;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Genera l'estratto conto CSV <b>in background</b> (lezione 18).
 * <ul>
 *   <li>{@code @TransactionalEventListener(AFTER_COMMIT)}: parte solo <b>dopo</b> il commit della richiesta.
 *       Se partisse prima, il thread in background potrebbe non trovare ancora la richiesta nel database.</li>
 *   <li>{@code @Async("esecutoreEstratti")}: gira su un thread del pool dedicato (vedi {@code AsyncConfig}),
 *       quindi la richiesta HTTP del cliente è già terminata con 202.</li>
 *   <li>{@code REQUIRES_NEW}: dopo il commit la transazione originale è chiusa, ne serve una nuova per scrivere.</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GeneratoreEstratti {

    private final RichiestaEstrattoRepository richiestaEstrattoRepository;
    private final MovimentoRepository movimentoRepository;
    private final MiniBankProperties properties;

    @Async("esecutoreEstratti")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void genera(EstrattoRichiesto evento) {
        RichiestaEstrattoEntity richiesta = richiestaEstrattoRepository.findById(evento.idRichiesta()).orElseThrow();
        log.info("Generazione estratto {} avviata", richiesta.getId());
        try {
            simulaElaborazioneLunga();
            YearMonth mese = YearMonth.parse(richiesta.getMese());
            List<MovimentoEntity> movimenti = movimentoRepository.findByContoIdAndDataOraBetweenOrderByDataOraAsc(
                    richiesta.getConto().getId(), mese.atDay(1).atStartOfDay(), mese.plusMonths(1).atDay(1).atStartOfDay());
            richiesta.completa(csv(movimenti));
            log.info("Estratto {} pronto: {} movimenti", richiesta.getId(), movimenti.size());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            richiesta.fallisci("Elaborazione interrotta");
        } catch (RuntimeException e) {
            log.error("Generazione dell'estratto {} fallita", richiesta.getId(), e);
            richiesta.fallisci("Errore durante la generazione dell'estratto");
        }
    }

    /** Formato CSV con il punto e virgola, come lo apre Excel in italiano. */
    private static String csv(List<MovimentoEntity> movimenti) {
        String righe = movimenti.stream()
                .map(m -> String.join(";",
                        m.getDataOra().toString(),
                        m.getTipo().name(),
                        m.getImporto().valore().toPlainString(),
                        "\"" + m.getCausale().replace("\"", "\"\"") + "\"",
                        m.getSaldoDopo().valore().toPlainString()))
                .collect(Collectors.joining("\n"));
        return "data;tipo;importo;causale;saldo\n" + righe + (righe.isEmpty() ? "" : "\n");
    }

    /** Un vero estratto (PDF, migliaia di movimenti, archivio documentale) richiede secondi: lo simuliamo. */
    private void simulaElaborazioneLunga() throws InterruptedException {
        Thread.sleep(properties.estratti().ritardoSimulato());
    }
}
