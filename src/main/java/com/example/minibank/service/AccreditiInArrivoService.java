package com.example.minibank.service;

import com.example.minibank.exception.ErrorCode;
import com.example.minibank.exception.MiniBankException;
import com.example.minibank.integrazione.AccreditoInArrivo;
import com.example.minibank.integrazione.EsitoAccredito;
import com.example.minibank.repository.ContoRepository;
import com.example.minibank.repository.MovimentoRepository;
import com.example.minibank.repository.model.ContoEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registra sui conti MiniBank gli accrediti arrivati da altre banche (lezione 22).
 * <p>
 * Il service non sa nulla di file, XML o Camel: riceve un {@link AccreditoInArrivo} e restituisce un esito.
 * La stessa logica funziona per un file in una cartella, una chiamata REST o, domani, un messaggio su una coda.
 * <p>
 * <b>Idempotente</b>: il riferimento della banca mittente diventa il riferimento del movimento. Se il movimento c'è già
 * (stesso flusso ricevuto due volte, succede), l'accredito non si ripete.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccreditiInArrivoService {

    private final ContoRepository contoRepository;
    private final MovimentoRepository movimentoRepository;

    @Transactional
    public EsitoAccredito registra(AccreditoInArrivo accredito) {
        ContoEntity conto = contoRepository.findByIban(accredito.ibanBeneficiario())
                .orElseThrow(() -> new MiniBankException(ErrorCode.CONTO_NON_TROVATO, accredito.ibanBeneficiario().valore()));

        if (movimentoRepository.existsByContoIdAndRiferimento(conto.getId(), accredito.riferimento())) {
            log.info("Accredito rif={} già registrato: ignorato", accredito.riferimento());
            return EsitoAccredito.giaRegistrato(accredito.riferimento());
        }

        String causale = "Bonifico da " + accredito.ordinante()
                + (accredito.causale().isBlank() ? "" : " - " + accredito.causale());
        movimentoRepository.save(conto.accredita(accredito.importo(), causale, accredito.riferimento()));
        log.info("Accredito rif={} registrato sul conto id={}", accredito.riferimento(), conto.getId());
        return EsitoAccredito.registrato(accredito.riferimento());
    }
}
