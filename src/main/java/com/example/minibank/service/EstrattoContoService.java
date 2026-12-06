package com.example.minibank.service;

import com.example.minibank.domain.Iban;
import com.example.minibank.exception.ErrorCode;
import com.example.minibank.exception.MiniBankException;
import com.example.minibank.repository.ContoRepository;
import com.example.minibank.repository.RichiestaEstrattoRepository;
import com.example.minibank.repository.model.ContoEntity;
import com.example.minibank.repository.model.RichiestaEstrattoEntity;
import com.example.minibank.service.dto.StatoEstratto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.YearMonth;

/**
 * Estratti conto asincroni (lezione 18): la richiesta si registra subito, il file arriva dopo.
 * <p>
 * Schema "202 Accepted": invece di far aspettare il client per secondi (e tenere occupato un thread di Tomcat),
 * si risponde subito "richiesta accettata, controlla qui lo stato". Il client interroga lo stato finché è PRONTO.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EstrattoContoService {

    private final ContoRepository contoRepository;
    private final RichiestaEstrattoRepository richiestaEstrattoRepository;
    private final ApplicationEventPublisher eventi;

    @Transactional
    public StatoEstratto richiedi(Iban iban, YearMonth mese) {
        ContoEntity conto = contoRepository.findByIban(iban)
                .orElseThrow(() -> new MiniBankException(ErrorCode.CONTO_NON_TROVATO, iban.valore()));
        RichiestaEstrattoEntity richiesta = richiestaEstrattoRepository.save(new RichiestaEstrattoEntity(conto, mese));
        // L'evento viene consegnato al GeneratoreEstratti solo DOPO il commit di questa transazione
        eventi.publishEvent(new EstrattoRichiesto(richiesta.getId()));
        log.info("Richiesto estratto {} del mese {} per il conto id={}", richiesta.getId(), mese, conto.getId());
        return stato(richiesta);
    }

    @Transactional(readOnly = true)
    public StatoEstratto stato(String id) {
        return stato(trova(id));
    }

    /** Il contenuto CSV, solo quando l'estratto è pronto (altrimenti 409: riprovare più tardi). */
    @Transactional(readOnly = true)
    public String csv(String id) {
        RichiestaEstrattoEntity richiesta = trova(id);
        if (richiesta.getStato() != RichiestaEstrattoEntity.Stato.PRONTO) {
            throw new MiniBankException(ErrorCode.ESTRATTO_NON_PRONTO, id);
        }
        return richiesta.getContenuto();
    }

    private RichiestaEstrattoEntity trova(String id) {
        return richiestaEstrattoRepository.findById(id)
                .orElseThrow(() -> new MiniBankException(ErrorCode.ESTRATTO_NON_TROVATO, id));
    }

    private static StatoEstratto stato(RichiestaEstrattoEntity richiesta) {
        return new StatoEstratto(richiesta.getId(), richiesta.getConto().getIban().valore(), richiesta.getMese(),
                richiesta.getStato().name(), richiesta.getErrore(), richiesta.getDataRichiesta(),
                richiesta.getDataCompletamento());
    }
}
