package com.example.minibank.service;

import com.example.minibank.client.antiriciclaggio.AntiriciclaggioClient;
import com.example.minibank.client.antiriciclaggio.VerificaResponse;
import com.example.minibank.config.MiniBankProperties;
import com.example.minibank.exception.ErrorCode;
import com.example.minibank.exception.MiniBankException;
import com.example.minibank.logging.DatiSensibili;
import com.example.minibank.repository.ClienteRepository;
import com.example.minibank.repository.model.ClienteEntity;
import com.example.minibank.service.dto.ClienteDto;
import com.example.minibank.service.mapper.ClienteMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.Period;
import java.util.List;

/**
 * Anagrafica dei clienti di MiniBank. Riceve e restituisce {@link ClienteDto}.
 * <p>
 * Qui vivono le <b>regole di business</b> (validazione semantica): unicità di codice fiscale
 * ed email, cliente maggiorenne, verifica antiriciclaggio (lezione 07). La validazione sintattica sta nella request.
 * <p>
 * <b>Lezione 06 - quale livello di log?</b>
 * <ul>
 *   <li>{@code DEBUG}: dettagli utili solo durante lo sviluppo o un'analisi (ingresso nei metodi, parametri).
 *       In produzione è spento: costa poco lasciarlo nel codice.</li>
 *   <li>{@code INFO}: fatti di business che vogliamo sempre vedere (cliente registrato, eliminato).</li>
 *   <li>{@code WARN}: qualcosa è andato storto ma è previsto e gestito (richiesta rifiutata) → lo logga l'handler.</li>
 *   <li>{@code ERROR}: un errore che richiede l'intervento di qualcuno → lo logga l'handler, con lo stack trace.</li>
 * </ul>
 * Mai dati personali in chiaro: si usano gli id o i valori mascherati con {@link DatiSensibili}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClienteService {

    private final ClienteRepository clienteRepository;
    private final ClienteMapper clienteMapper;
    private final AntiriciclaggioClient antiriciclaggioClient;
    private final MiniBankProperties properties;

    @Transactional
    public ClienteDto registra(ClienteDto cliente) {
        // Placeholder {}: la stringa si compone solo se il livello DEBUG è attivo (niente concatenazioni con +)
        log.debug("Registrazione cliente cf={} email={}",
                DatiSensibili.codiceFiscale(cliente.codiceFiscale()), DatiSensibili.email(cliente.email()));
        verificaMaggiorenne(cliente.dataNascita());
        if (clienteRepository.existsByCodiceFiscale(cliente.codiceFiscale())) {
            throw new MiniBankException(ErrorCode.CODICE_FISCALE_GIA_REGISTRATO, cliente.codiceFiscale());
        }
        if (clienteRepository.existsByEmail(cliente.email())) {
            throw new MiniBankException(ErrorCode.EMAIL_GIA_REGISTRATA, cliente.email());
        }
        // Lezione 07: verifica esterna, fatta per ultima (è la più costosa) e solo se i controlli interni sono passati
        VerificaResponse verifica = antiriciclaggioClient.verifica(cliente.codiceFiscale());
        if (!verifica.isConsentito()) {
            log.warn("Registrazione bloccata dalla verifica antiriciclaggio rif={}", verifica.riferimento());
            throw new MiniBankException(ErrorCode.CLIENTE_NON_AMMISSIBILE);
        }
        ClienteEntity salvato = clienteRepository.save(clienteMapper.toEntity(cliente));
        log.info("Registrato cliente id={} verifica antiriciclaggio rif={}", salvato.getId(), verifica.riferimento());
        return clienteMapper.toDto(salvato);
    }

    @Transactional(readOnly = true)
    public List<ClienteDto> elenco() {
        List<ClienteDto> clienti = clienteRepository.findAll().stream()
                .map(clienteMapper::toDto)
                .toList();
        log.debug("Elenco clienti: {} risultati", clienti.size());
        return clienti;
    }

    @Transactional(readOnly = true)
    public ClienteDto trova(Long id) {
        log.debug("Ricerca cliente id={}", id);
        return clienteMapper.toDto(trovaEntity(id));
    }

    /** Ricerca con query derivate: per cognome (lezione 01) o per città (lezione 02). */
    @Transactional(readOnly = true)
    public List<ClienteDto> cerca(String cognome, String citta) {
        List<ClienteEntity> trovati = citta != null
                ? clienteRepository.findByCittaIgnoreCase(citta)
                : clienteRepository.findByCognomeContainingIgnoreCaseOrderByCognomeAscNomeAsc(cognome == null ? "" : cognome);
        log.debug("Ricerca clienti cognome={} citta={}: {} risultati", cognome, citta, trovati.size());
        return trovati.stream().map(clienteMapper::toDto).toList();
    }

    @Transactional
    public ClienteDto aggiorna(Long id, ClienteDto cliente) {
        log.debug("Aggiornamento cliente id={}", id);
        ClienteEntity entity = trovaEntity(id);
        verificaMaggiorenne(cliente.dataNascita());
        if (clienteRepository.existsByCodiceFiscaleAndIdNot(cliente.codiceFiscale(), id)) {
            throw new MiniBankException(ErrorCode.CODICE_FISCALE_GIA_REGISTRATO, cliente.codiceFiscale());
        }
        if (clienteRepository.existsByEmailAndIdNot(cliente.email(), id)) {
            throw new MiniBankException(ErrorCode.EMAIL_GIA_REGISTRATA, cliente.email());
        }
        clienteMapper.aggiorna(entity, cliente);
        log.info("Aggiornato cliente id={}", id);
        return clienteMapper.toDto(entity);
    }

    @Transactional
    public void elimina(Long id) {
        ClienteEntity cliente = trovaEntity(id);
        // Lezione 09: la relazione bidirezionale permette di chiedere all'entity se ha dei conti
        if (!cliente.getConti().isEmpty()) {
            throw new MiniBankException(ErrorCode.CLIENTE_CON_CONTI, id);
        }
        clienteRepository.delete(cliente);
        log.info("Eliminato cliente id={}", id);
    }

    /** Un solo punto in cui "non trovato" diventa un errore: tutti i metodi lo riusano. */
    private ClienteEntity trovaEntity(Long id) {
        return clienteRepository.findById(id)
                .orElseThrow(() -> new MiniBankException(ErrorCode.CLIENTE_NON_TROVATO, id));
    }

    /** Lezione 08: l'età minima viene dalla configurazione (minibank.clienti.eta-minima). */
    private void verificaMaggiorenne(LocalDate dataNascita) {
        if (Period.between(dataNascita, LocalDate.now()).getYears() < properties.clienti().etaMinima()) {
            throw new MiniBankException(ErrorCode.CLIENTE_MINORENNE);
        }
    }
}
