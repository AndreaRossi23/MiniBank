package com.example.minibank.service;

import com.example.minibank.config.MiniBankProperties;
import com.example.minibank.domain.Importo;
import com.example.minibank.repository.ContoRepository;
import com.example.minibank.service.AddebitoCanoneConto.Risultato;
import com.example.minibank.service.dto.EsitoCanoni;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.YearMonth;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Addebito del canone mensile su tutti i conti (lezione 18).
 * <p>
 * Lo lancia il job pianificato ({@code CanoneMensileJob}) il primo del mese, ma si può lanciare anche a mano
 * dall'operatore (es. per recuperare un mese saltato): grazie all'idempotenza non ci sono doppi addebiti.
 * <p>
 * Niente {@code @Transactional} qui: la transazione è <b>per conto</b>, in {@link AddebitoCanoneConto}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CanoneMensileService {

    private final ContoRepository contoRepository;
    private final AddebitoCanoneConto addebitoCanoneConto;
    private final MiniBankProperties properties;

    public EsitoCanoni addebitaCanoni(YearMonth mese) {
        Importo canone = new Importo(properties.canone().importo());
        Map<Risultato, Integer> conteggi = new EnumMap<>(Risultato.class);
        if (canone.isZero()) {
            log.info("Canone mensile a zero: nessun addebito per {}", mese);
            return new EsitoCanoni(mese, 0, 0, 0);
        }

        long inizio = System.currentTimeMillis();
        List<Long> conti = contoRepository.idDiTuttiIConti();
        log.info("Addebito canone {} di {} su {} conti", mese, canone, conti.size());
        for (Long contoId : conti) {
            conteggi.merge(addebitoCanoneConto.addebita(contoId, mese, canone), 1, Integer::sum);
        }

        EsitoCanoni esito = new EsitoCanoni(mese,
                conteggi.getOrDefault(Risultato.ADDEBITATO, 0),
                conteggi.getOrDefault(Risultato.GIA_ADDEBITATO, 0),
                conteggi.getOrDefault(Risultato.SALDO_INSUFFICIENTE, 0));
        log.info("Canone {} completato in {} ms: {}", mese, System.currentTimeMillis() - inizio, esito);
        return esito;
    }
}
