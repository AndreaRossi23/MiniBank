package com.example.minibank.security;

import com.example.minibank.domain.Iban;
import com.example.minibank.repository.ContoRepository;
import com.example.minibank.repository.RichiestaEstrattoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Regole di autorizzazione che dipendono dai <b>dati</b>, non solo dal ruolo (lezione 14).
 * <p>
 * "Un cliente può vedere un conto" non si decide dall'URL: dipende da <i>quale</i> conto è.
 * Il bean si usa nelle espressioni {@code @PreAuthorize}:
 * <pre>
 * {@code @PreAuthorize("@autorizzazioni.puoAccedereAlConto(#iban, authentication)")}
 * </pre>
 */
@Component("autorizzazioni")
@RequiredArgsConstructor
public class Autorizzazioni {

    private final ContoRepository contoRepository;
    private final RichiestaEstrattoRepository richiestaEstrattoRepository;

    /**
     * L'operatore può accedere a qualunque conto; il cliente solo ai propri.
     * <p>
     * Se il conto non esiste, al cliente rispondiamo comunque "accesso negato" (403) e non "non trovato" (404):
     * altrimenti potrebbe scoprire quali IBAN esistono provando a indovinarli.
     */
    @Transactional(readOnly = true)
    public boolean puoAccedereAlConto(String iban, Authentication authentication) {
        if (haRuolo(authentication, "ROLE_OPERATORE")) {
            return true;
        }
        Long clienteId = clienteId(authentication);
        if (clienteId == null) {
            return false;
        }
        try {
            return contoRepository.findByIban(Iban.di(iban))
                    .map(conto -> clienteId.equals(conto.getCliente().getId()))
                    .orElse(false);
        } catch (IllegalArgumentException ibanNonValido) {
            return false;
        }
    }

    /** Lezione 18: un estratto conto è visibile a chi può vedere il suo conto. */
    @Transactional(readOnly = true)
    public boolean puoAccedereAllEstratto(String idEstratto, Authentication authentication) {
        if (haRuolo(authentication, "ROLE_OPERATORE")) {
            return true;
        }
        Long clienteId = clienteId(authentication);
        return clienteId != null && richiestaEstrattoRepository.findById(idEstratto)
                .map(estratto -> clienteId.equals(estratto.getConto().getCliente().getId()))
                .orElse(false);
    }

    /**
     * L'id dell'anagrafica del cliente autenticato, o null se non è un cliente.
     * Lezione 15: con i JWT il principal è il token stesso e il dato è nel claim {@code cliente_id}.
     */
    public static Long clienteId(Authentication authentication) {
        if (authentication == null) {
            return null;
        }
        if (authentication.getPrincipal() instanceof Jwt jwt && jwt.hasClaim(TokenService.CLAIM_CLIENTE_ID)) {
            return ((Number) jwt.getClaim(TokenService.CLAIM_CLIENTE_ID)).longValue();
        }
        if (authentication.getPrincipal() instanceof UtenteAutenticato utente) {
            return utente.clienteId();
        }
        return null;
    }

    private static boolean haRuolo(Authentication authentication, String ruolo) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> ruolo.equals(authority.getAuthority()));
    }
}
