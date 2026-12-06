package com.example.minibank.security;

import com.example.minibank.repository.UtenteRepository;
import com.example.minibank.repository.model.UtenteEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Il "ponte" tra Spring Security e il nostro database: dato uno username, restituisce l'utente
 * con l'hash della password. Il confronto della password lo fa Spring Security con il {@code PasswordEncoder}.
 */
@Service
@RequiredArgsConstructor
public class UtenteDetailsService implements UserDetailsService {

    private final UtenteRepository utenteRepository;

    @Override
    @Transactional(readOnly = true)
    public UtenteAutenticato loadUserByUsername(String username) {
        UtenteEntity utente = utenteRepository.findByUsername(username)
                // Il messaggio non arriva al client: Spring Security risponde sempre "credenziali non valide",
                // per non far capire a un attaccante quali username esistono
                .orElseThrow(() -> new UsernameNotFoundException("Utente non trovato"));
        Long clienteId = utente.getCliente() == null ? null : utente.getCliente().getId();
        return new UtenteAutenticato(utente.getUsername(), utente.getPasswordHash(), utente.getRuolo(),
                clienteId, utente.isAttivo());
    }
}
