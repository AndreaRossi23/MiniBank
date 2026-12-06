package com.example.minibank.service;

import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;
import com.example.minibank.exception.ErrorCode;
import com.example.minibank.exception.MiniBankException;
import com.example.minibank.repository.ClienteRepository;
import com.example.minibank.repository.ContoRepository;
import com.example.minibank.repository.MovimentoRepository;
import com.example.minibank.repository.model.ClienteEntity;
import com.example.minibank.repository.model.ContoEntity;
import com.example.minibank.service.dto.ContoDto;
import com.example.minibank.service.dto.MovimentoDto;
import com.example.minibank.service.mapper.ContoMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Apertura e consultazione dei conti, versamenti, estratto conto.
 * <p>
 * Lezione 09: il {@code ContoService} della lezione 00 (conti in una mappa) diventa persistente.
 * Le regole restano nell'entity ({@code conto.accredita(...)}), il service coordina:
 * legge, chiama il dominio, salva.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ContoService {

    private static final int TENTATIVI_IBAN = 5;

    private final ContoRepository contoRepository;
    private final MovimentoRepository movimentoRepository;
    private final ClienteRepository clienteRepository;
    private final GeneratoreIban generatoreIban;
    private final ContoMapper contoMapper;

    @Transactional
    public ContoDto apriConto(Long clienteId, Importo depositoIniziale) {
        ClienteEntity cliente = clienteRepository.findById(clienteId)
                .orElseThrow(() -> new MiniBankException(ErrorCode.CLIENTE_NON_TROVATO, clienteId));

        ContoEntity conto = contoRepository.save(new ContoEntity(nuovoIbanLibero(), cliente));
        if (depositoIniziale != null && !depositoIniziale.isZero()) {
            movimentoRepository.save(conto.accredita(depositoIniziale, "Deposito iniziale", nuovoRiferimento()));
        }
        log.info("Aperto conto id={} per cliente id={}", conto.getId(), clienteId);
        return contoMapper.toDto(conto);
    }

    @Transactional(readOnly = true)
    public List<ContoDto> contiDelCliente(Long clienteId) {
        if (!clienteRepository.existsById(clienteId)) {
            throw new MiniBankException(ErrorCode.CLIENTE_NON_TROVATO, clienteId);
        }
        return contoRepository.findByClienteIdOrderByDataAperturaAsc(clienteId).stream()
                .map(contoMapper::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public ContoDto trova(Iban iban) {
        return contoMapper.toDto(trovaEntity(iban));
    }

    /** Elenco paginato di tutti i conti (vista operatore): projection, una sola query. */
    @Transactional(readOnly = true)
    public Page<ContoDto> elenco(Pageable pageable) {
        return contoRepository.riepilogo(pageable).map(contoMapper::toDto);
    }

    @Transactional
    public MovimentoDto versa(Iban iban, Importo importo, String causale) {
        ContoEntity conto = trovaEntity(iban);
        MovimentoDto movimento = contoMapper.toDto(
                movimentoRepository.save(conto.accredita(importo, causale, nuovoRiferimento())));
        log.info("Versamento sul conto id={} rif={}", conto.getId(), movimento.riferimento());
        return movimento;
    }

    /** Estratto conto a pagine: prima verifica che il conto esista (404 invece di una pagina vuota). */
    @Transactional(readOnly = true)
    public Page<MovimentoDto> movimenti(Iban iban, Pageable pageable) {
        if (!contoRepository.existsByIban(iban)) {
            throw new MiniBankException(ErrorCode.CONTO_NON_TROVATO, iban.valore());
        }
        return movimentoRepository.findByContoIban(iban, pageable).map(contoMapper::toDto);
    }

    ContoEntity trovaEntity(Iban iban) {
        return contoRepository.findByIban(iban)
                .orElseThrow(() -> new MiniBankException(ErrorCode.CONTO_NON_TROVATO, iban.valore()));
    }

    static String nuovoRiferimento() {
        return UUID.randomUUID().toString();
    }

    private Iban nuovoIbanLibero() {
        for (int tentativo = 0; tentativo < TENTATIVI_IBAN; tentativo++) {
            Iban iban = generatoreIban.nuovoIban();
            if (!contoRepository.existsByIban(iban)) {
                return iban;
            }
        }
        throw new IllegalStateException("Impossibile generare un IBAN libero");
    }
}
