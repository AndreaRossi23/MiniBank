package com.example.minibank.security;

import com.example.minibank.domain.Ruolo;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Traduce un token di <b>Keycloak</b> nell'autenticazione di Spring Security (lezione 16).
 * <p>
 * Ogni identity provider mette i ruoli in un posto diverso. Keycloak li mette in
 * {@code "realm_access": { "roles": ["OPERATORE", "default-roles-minibank", ...] }}.
 * Teniamo <b>solo</b> i ruoli che MiniBank conosce ({@link Ruolo}), ignorando gli altri:
 * un ruolo aggiunto per sbaglio nell'identity provider non deve aprire porte nell'applicazione.
 * <p>
 * Il nome dell'utente è {@code preferred_username} (il {@code sub} di Keycloak è un UUID).
 * Un token di Keycloak non ha mai {@code cliente_id}: dall'SSO entrano solo dipendenti.
 */
public class RuoliKeycloakConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private static final Set<String> RUOLI_DI_MINIBANK = Arrays.stream(Ruolo.values())
            .map(Ruolo::name).collect(Collectors.toSet());

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        Collection<SimpleGrantedAuthority> authorities = ruoliDelRealm(jwt).stream()
                .filter(RUOLI_DI_MINIBANK::contains)
                .filter(ruolo -> !ruolo.equals(Ruolo.CLIENTE.name())) // i clienti non passano dall'SSO aziendale
                .map(ruolo -> new SimpleGrantedAuthority("ROLE_" + ruolo))
                .toList();
        return new JwtAuthenticationToken(jwt, authorities, jwt.getClaimAsString("preferred_username"));
    }

    @SuppressWarnings("unchecked")
    private static List<String> ruoliDelRealm(Jwt jwt) {
        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        if (realmAccess == null || !(realmAccess.get("roles") instanceof Collection<?> ruoli)) {
            return List.of();
        }
        return ((Collection<Object>) ruoli).stream().map(String::valueOf).toList();
    }
}
