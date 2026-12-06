package com.example.minibank.service;

import com.example.minibank.repository.ClienteRepository;
import com.example.minibank.repository.model.ClienteEntity;
import com.example.minibank.service.dto.ClienteDto;
import com.example.minibank.service.mapper.ClienteMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Anagrafica dei clienti di MiniBank. Riceve e restituisce {@link ClienteDto}:
 * le entity non escono mai da questa classe.
 * <p>
 * <b>Lezione 02:</b> la mappa in memoria della lezione 01 è sostituita dal {@link ClienteRepository}.
 * {@code @Transactional} apre una transazione sul database: se qualcosa fallisce a metà,
 * le modifiche vengono annullate (lo sfrutteremo per il bonifico nella lezione 09).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClienteService {

    private final ClienteRepository clienteRepository;
    private final ClienteMapper clienteMapper;

    @Transactional
    public ClienteDto registra(ClienteDto cliente) {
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
    public Optional<ClienteDto> trova(Long id) {
        return clienteRepository.findById(id).map(clienteMapper::toDto);
    }

    /** Ricerca con query derivate: per cognome (lezione 01) o per città (esercizio della lezione 02). */
    @Transactional(readOnly = true)
    public List<ClienteDto> cerca(String cognome, String citta) {
        List<ClienteEntity> trovati = citta != null
                ? clienteRepository.findByCittaIgnoreCase(citta)
                : clienteRepository.findByCognomeContainingIgnoreCaseOrderByCognomeAscNomeAsc(cognome == null ? "" : cognome);
        return trovati.stream().map(clienteMapper::toDto).toList();
    }

    /**
     * Si legge l'entity, si modificano i campi e a fine transazione Hibernate scrive
     * l'UPDATE da solo ("dirty checking"): non serve chiamare save().
     */
    @Transactional
    public Optional<ClienteDto> aggiorna(Long id, ClienteDto cliente) {
        return clienteRepository.findById(id).map(entity -> {
            clienteMapper.aggiorna(entity, cliente);
            return clienteMapper.toDto(entity);
        });
    }

    /** Restituisce false se il cliente non esiste, così il controller può rispondere 404. */
    @Transactional
    public boolean elimina(Long id) {
        if (!clienteRepository.existsById(id)) {
            return false;
        }
        clienteRepository.deleteById(id);
        log.info("Eliminato cliente con id {}", id);
        return true;
    }
}
