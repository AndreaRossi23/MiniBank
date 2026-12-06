package com.example.minibank.service;

import com.example.minibank.exception.ErrorCode;
import com.example.minibank.exception.MiniBankException;
import com.example.minibank.repository.ClienteRepository;
import com.example.minibank.repository.UtenteRepository;
import com.example.minibank.repository.model.UtenteEntity;
import com.example.minibank.service.dto.ClienteDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registrazione online (lezione 14): crea l'anagrafica del cliente <b>e</b> le sue credenziali.
 * <p>
 * Tutto in una transazione: {@code ClienteService.registra} è anch'esso {@code @Transactional} e,
 * chiamato da qui, <b>partecipa</b> alla stessa transazione (propagazione REQUIRED, il default).
 * Se il salvataggio dell'utente fallisce, anche il cliente appena creato viene annullato.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RegistrazioneService {

    private final ClienteService clienteService;
    private final ClienteRepository clienteRepository;
    private final UtenteRepository utenteRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public ClienteDto registra(ClienteDto datiAnagrafici, String username, String password) {
        // Controllo prima dello username: non ha senso chiamare il servizio antiriciclaggio se poi falliamo qui
        if (utenteRepository.existsByUsername(username)) {
            throw new MiniBankException(ErrorCode.USERNAME_GIA_USATO, username);
        }
        ClienteDto cliente = clienteService.registra(datiAnagrafici);
        utenteRepository.save(UtenteEntity.cliente(username, passwordEncoder.encode(password),
                clienteRepository.getReferenceById(cliente.id())));
        log.info("Registrazione online completata per cliente id={}", cliente.id());
        return cliente;
    }
}
