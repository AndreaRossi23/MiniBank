package com.example.minibank.service;

import com.example.minibank.exception.ErrorCode;
import com.example.minibank.exception.MiniBankException;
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
 * <b>Lezione 04:</b> il service non restituisce più {@code Optional} o {@code boolean} per dire
 * "non trovato": lancia una {@link MiniBankException} con il codice d'errore giusto.
 * Qui vivono le <b>regole di business</b> (validazione semantica): unicità di codice fiscale
 * ed email, cliente maggiorenne. La validazione sintattica sta nella request.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClienteService {

    private static final int ETA_MINIMA = 18;

    private final ClienteRepository clienteRepository;
    private final ClienteMapper clienteMapper;

    @Transactional
    public ClienteDto registra(ClienteDto cliente) {
        verificaMaggiorenne(cliente.dataNascita());
        if (clienteRepository.existsByCodiceFiscale(cliente.codiceFiscale())) {
            throw new MiniBankException(ErrorCode.CODICE_FISCALE_GIA_REGISTRATO, cliente.codiceFiscale());
        }
        if (clienteRepository.existsByEmail(cliente.email())) {
            throw new MiniBankException(ErrorCode.EMAIL_GIA_REGISTRATA, cliente.email());
        }
        ClienteEntity salvato = clienteRepository.save(clienteMapper.toEntity(cliente));
        log.info("Registrato cliente con id {}", salvato.getId());
        return clienteMapper.toDto(salvato);
    }

    @Transactional(readOnly = true)
    public List<ClienteDto> elenco() {
        return clienteRepository.findAll().stream()
                .map(clienteMapper::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public ClienteDto trova(Long id) {
        return clienteMapper.toDto(trovaEntity(id));
    }

    /** Ricerca con query derivate: per cognome (lezione 01) o per città (lezione 02). */
    @Transactional(readOnly = true)
    public List<ClienteDto> cerca(String cognome, String citta) {
        List<ClienteEntity> trovati = citta != null
                ? clienteRepository.findByCittaIgnoreCase(citta)
                : clienteRepository.findByCognomeContainingIgnoreCaseOrderByCognomeAscNomeAsc(cognome == null ? "" : cognome);
        return trovati.stream().map(clienteMapper::toDto).toList();
    }

    @Transactional
    public ClienteDto aggiorna(Long id, ClienteDto cliente) {
        ClienteEntity entity = trovaEntity(id);
        verificaMaggiorenne(cliente.dataNascita());
        if (clienteRepository.existsByCodiceFiscaleAndIdNot(cliente.codiceFiscale(), id)) {
            throw new MiniBankException(ErrorCode.CODICE_FISCALE_GIA_REGISTRATO, cliente.codiceFiscale());
        }
        if (clienteRepository.existsByEmailAndIdNot(cliente.email(), id)) {
            throw new MiniBankException(ErrorCode.EMAIL_GIA_REGISTRATA, cliente.email());
        }
        clienteMapper.aggiorna(entity, cliente);
        return clienteMapper.toDto(entity);
    }

    @Transactional
    public void elimina(Long id) {
        clienteRepository.delete(trovaEntity(id));
        log.info("Eliminato cliente con id {}", id);
    }

    /** Un solo punto in cui "non trovato" diventa un errore: tutti i metodi lo riusano. */
    private ClienteEntity trovaEntity(Long id) {
        return clienteRepository.findById(id)
                .orElseThrow(() -> new MiniBankException(ErrorCode.CLIENTE_NON_TROVATO, id));
    }

    private static void verificaMaggiorenne(LocalDate dataNascita) {
        if (Period.between(dataNascita, LocalDate.now()).getYears() < ETA_MINIMA) {
            throw new MiniBankException(ErrorCode.CLIENTE_MINORENNE);
        }
    }
}
