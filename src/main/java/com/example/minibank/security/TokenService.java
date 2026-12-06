package com.example.minibank.security;

import com.example.minibank.config.MiniBankProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

/**
 * Emette i token JWT dopo un login riuscito (lezione 15).
 * <p>
 * Un JWT ha tre parti in Base64 separate da punti: <b>header</b> (algoritmo), <b>payload</b> (i "claim")
 * e <b>firma</b>. Il payload si legge senza chiave (prova su jwt.io): non è cifrato, è solo firmato.
 * Quindi niente dati sensibili nei claim. La firma garantisce che nessuno li abbia modificati.
 */
@Service
@RequiredArgsConstructor
public class TokenService {

    public static final String CLAIM_RUOLI = "ruoli";
    public static final String CLAIM_CLIENTE_ID = "cliente_id";

    private final JwtEncoder jwtEncoder;
    private final MiniBankProperties properties;

    public TokenEmesso emetti(UtenteAutenticato utente) {
        Instant adesso = Instant.now();
        Instant scadenza = adesso.plus(properties.jwt().durata());
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(properties.jwt().issuer())     // chi ha emesso il token
                .subject(utente.username())            // per chi
                .issuedAt(adesso)
                .expiresAt(scadenza)                   // fino a quando vale: breve, perché non si può revocare
                .claim(CLAIM_RUOLI, List.of(utente.ruolo().name()));
        if (utente.clienteId() != null) {
            // Così le richieste successive sanno "quale cliente sei" senza interrogare il database
            claims.claim(CLAIM_CLIENTE_ID, utente.clienteId());
        }
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
        return new TokenEmesso(token, properties.jwt().durata().toSeconds());
    }

    public record TokenEmesso(String valore, long durataSecondi) {
    }
}
