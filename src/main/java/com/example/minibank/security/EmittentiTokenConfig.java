package com.example.minibank.security;

import com.example.minibank.config.MiniBankProperties;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationManagerResolver;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider;
import org.springframework.security.oauth2.server.resource.authentication.JwtIssuerAuthenticationManagerResolver;

import java.util.List;
import java.util.Map;

/**
 * Chi può emettere token accettati da MiniBank (lezione 16). Due emittenti, due chiavi, due regole:
 * <ul>
 *   <li>{@code iss = minibank}: i <b>clienti</b>, login dell'home banking (lezione 15). Firma HS256 con la nostra chiave,
 *       ruoli nel claim {@code ruoli}.</li>
 *   <li>{@code iss = Keycloak}: i <b>dipendenti</b>, SSO aziendale. Firma RS256 verificata con la chiave
 *       <i>pubblica</i> di Keycloak, ruoli in {@code realm_access.roles}.</li>
 * </ul>
 * {@link JwtIssuerAuthenticationManagerResolver} legge il claim {@code iss} del token e sceglie il gestore giusto,
 * che poi verifica firma, scadenza e audience. Un emittente sconosciuto → 401.
 */
@Slf4j
@Configuration
public class EmittentiTokenConfig {

    @Bean
    public AuthenticationManagerResolver<HttpServletRequest> risolutoreEmittenti(JwtDecoder jwtDecoder,
                                                                                MiniBankProperties properties) {
        // 1. I nostri token (lezione 15)
        JwtAuthenticationProvider minibank = new JwtAuthenticationProvider(jwtDecoder);
        minibank.setJwtAuthenticationConverter(SecurityConfig.ruoliDalToken());

        // 2. I token dell'SSO aziendale (Keycloak)
        MiniBankProperties.Sso sso = properties.sso();
        JwtAuthenticationProvider keycloak = new JwtAuthenticationProvider(decoderSso(sso));
        keycloak.setJwtAuthenticationConverter(new RuoliKeycloakConverter());

        Map<String, AuthenticationManager> perEmittente = Map.of(
                properties.jwt().issuer(), minibank::authenticate,
                sso.issuer(), keycloak::authenticate);
        log.info("Emittenti di token accettati: {}", perEmittente.keySet());
        return new JwtIssuerAuthenticationManagerResolver(perEmittente::get);
    }

    /**
     * Decoder dei token di Keycloak: scarica le chiavi pubbliche (JWKS) <b>alla prima richiesta</b>, non all'avvio.
     * Così MiniBank parte anche se Keycloak è momentaneamente giù: ne risentono solo i login dei dipendenti.
     * <p>
     * Oltre a firma, scadenza e issuer si verifica l'<b>audience</b> ({@code aud}): il token deve essere stato
     * emesso <i>per</i> MiniBank, non per un'altra applicazione dello stesso identity provider.
     */
    static JwtDecoder decoderSso(MiniBankProperties.Sso sso) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(sso.jwkSetUri().toString()).build();
        OAuth2TokenValidator<Jwt> audience = new JwtClaimValidator<List<String>>("aud",
                aud -> aud != null && aud.contains(sso.audience()));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(sso.issuer()), audience));
        return decoder;
    }
}
