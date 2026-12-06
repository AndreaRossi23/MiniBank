package com.example.minibank.service;

import com.example.minibank.domain.TipoProdotto;
import com.example.minibank.exception.ErrorCode;
import com.example.minibank.exception.MiniBankException;
import com.example.minibank.repository.ProdottoRepository;
import com.example.minibank.repository.model.ProdottoDocument;
import com.example.minibank.service.dto.ProdottoDto;
import com.example.minibank.service.mapper.ProdottoMapper;
import lombok.RequiredArgsConstructor;
import com.example.minibank.config.CacheConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

/**
 * Catalogo dei prodotti MiniBank su MongoDB (lezione 11).
 * <p>
 * Niente {@code @Transactional}: ogni operazione qui tocca un solo documento, e in MongoDB la scrittura
 * di un singolo documento è già atomica. Le transazioni multi-documento esistono (con un replica set)
 * ma, se servono spesso, è il segnale che quei dati stanno meglio in un database relazionale.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProdottoService {

    private final ProdottoRepository prodottoRepository;
    private final ProdottoMapper prodottoMapper;

    /**
     * Prodotti attivi, tutti o di un tipo. Lezione 18: in cache, una voce per tipo (più una per "tutti").
     * Va bene mettere in cache dei record: sono immutabili, nessuno può modificare la copia condivisa.
     */
    @Cacheable(cacheNames = CacheConfig.CATALOGO, key = "#tipo == null ? 'TUTTI' : #tipo.name()")
    public List<ProdottoDto> catalogo(TipoProdotto tipo) {
        List<ProdottoDocument> prodotti = tipo == null
                ? prodottoRepository.findByAttivoTrueOrderByTipoAscNomeAsc()
                : prodottoRepository.findByTipoAndAttivoTrueOrderByCanoneMensileAsc(tipo);
        return prodotti.stream().map(prodottoMapper::toDto).toList();
    }

    public List<ProdottoDto> conCanoneFinoA(BigDecimal canoneMassimo) {
        return prodottoRepository.findByAttivoTrueAndCanoneMensileLessThanEqualOrderByCanoneMensileAsc(canoneMassimo)
                .stream().map(prodottoMapper::toDto).toList();
    }

    public List<ProdottoDto> carteDelCircuito(String circuito) {
        return prodottoRepository.carteDelCircuito(circuito.toUpperCase()).stream().map(prodottoMapper::toDto).toList();
    }

    public ProdottoDto trova(String codice) {
        return prodottoMapper.toDto(trovaDocumento(codice));
    }

    /** Il catalogo è cambiato: la cache va svuotata, altrimenti i clienti vedrebbero dati vecchi. */
    @CacheEvict(cacheNames = CacheConfig.CATALOGO, allEntries = true)
    public ProdottoDto crea(ProdottoDto prodotto) {
        if (prodottoRepository.existsByCodice(prodotto.codice())) {
            throw new MiniBankException(ErrorCode.PRODOTTO_GIA_ESISTENTE, prodotto.codice());
        }
        ProdottoDocument salvato = prodottoRepository.save(prodottoMapper.toDocument(prodotto));
        log.info("Creato prodotto {} ({})", salvato.getCodice(), salvato.getTipo());
        return prodottoMapper.toDto(salvato);
    }

    /**
     * I prodotti non si cancellano: ci sono clienti che li hanno sottoscritti.
     * Si <b>disattivano</b> (soft delete): spariscono dal catalogo ma restano consultabili.
     */
    @CacheEvict(cacheNames = CacheConfig.CATALOGO, allEntries = true)
    public void disattiva(String codice) {
        ProdottoDocument prodotto = trovaDocumento(codice);
        prodotto.setAttivo(false);
        prodottoRepository.save(prodotto);
        log.info("Disattivato prodotto {}", codice);
    }

    private ProdottoDocument trovaDocumento(String codice) {
        return prodottoRepository.findByCodice(codice)
                .orElseThrow(() -> new MiniBankException(ErrorCode.PRODOTTO_NON_TROVATO, codice));
    }
}
