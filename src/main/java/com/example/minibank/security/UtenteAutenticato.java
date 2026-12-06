package com.example.minibank.security;

import com.example.minibank.domain.Ruolo;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

/**
 * L'utente autenticato, come lo vede Spring Security ({@link UserDetails}).
 * <p>
 * Oltre a username, hash della password e ruoli porta il {@code clienteId}: serve per decidere
 * se un cliente può vedere un certo conto (è il suo?) senza rileggere ogni volta il database.
 * <p>
 * Convenzione di Spring Security: i ruoli sono authority con prefisso {@code ROLE_}.
 * {@code hasRole("OPERATORE")} controlla l'authority {@code ROLE_OPERATORE}.
 */
public record UtenteAutenticato(
        String username,
        String passwordHash,
        Ruolo ruolo,
        Long clienteId,
        boolean attivo
) implements UserDetails {

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + ruolo.name()));
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isEnabled() {
        return attivo;
    }

    /** Mai la password nei log, nemmeno l'hash. */
    @Override
    public String toString() {
        return "UtenteAutenticato[" + username + ", " + ruolo + "]";
    }
}
