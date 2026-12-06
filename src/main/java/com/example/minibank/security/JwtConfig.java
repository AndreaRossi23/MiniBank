package com.example.minibank.security;

import com.example.minibank.config.MiniBankProperties;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.util.Base64;

/**
 * Chiave, encoder e decoder dei token JWT di MiniBank (lezione 15).
 * <p>
 * <b>HS256</b> (HMAC con SHA-256): la stessa chiave segreta firma e verifica. Va bene quando chi emette
 * il token e chi lo verifica sono la stessa applicazione. Quando a verificare sono altri servizi si usa
 * una coppia di chiavi (RS256): il privato firma, il pubblico verifica (lo vedremo con Keycloak, lezione 16).
 */
@Configuration
public class JwtConfig {

    /** HS256 richiede una chiave di almeno 256 bit: più corta, la firma si può forzare. */
    private static final int BYTE_MINIMI_CHIAVE = 32;

    @Bean
    public SecretKey chiaveFirmaJwt(MiniBankProperties properties) {
        byte[] chiave = Base64.getDecoder().decode(properties.jwt().secret());
        if (chiave.length < BYTE_MINIMI_CHIAVE) {
            throw new IllegalStateException("minibank.jwt.secret deve essere una chiave Base64 di almeno "
                    + BYTE_MINIMI_CHIAVE + " byte (256 bit)");
        }
        return new SecretKeySpec(chiave, "HmacSHA256");
    }

    @Bean
    public JwtEncoder jwtEncoder(SecretKey chiaveFirmaJwt) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(chiaveFirmaJwt));
    }

    /**
     * Il decoder verifica firma, scadenza ({@code exp}) e, in più, che il token sia stato emesso da noi ({@code iss}).
     * Un token scaduto, alterato o di un altro emittente viene rifiutato con 401.
     */
    @Bean
    public JwtDecoder jwtDecoder(SecretKey chiaveFirmaJwt, MiniBankProperties properties) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(chiaveFirmaJwt)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.jwt().issuer()));
        return decoder;
    }
}
