package com.example.minibank.security;

import com.example.minibank.support.TestDiIntegrazione;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockserver.integration.ClientAndServer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.mockserver.model.HttpRequest.request;
import static org.mockserver.model.HttpResponse.response;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Single Sign-On dei dipendenti (lezione 16) <b>senza</b> avviare Keycloak.
 * <p>
 * Un identity provider OIDC, per chi verifica i token, è due cose: un <b>issuer</b> (il claim {@code iss})
 * e un <b>JWKS</b> (l'URL da cui scaricare le chiavi pubbliche). Qui generiamo una coppia di chiavi RSA,
 * pubblichiamo quella pubblica con MockServer e firmiamo con quella privata token "in stile Keycloak".
 * Così si verifica la configurazione di MiniBank in pochi millisecondi; il Keycloak vero si prova con docker compose.
 */
@TestDiIntegrazione
class SsoIntegrationTest {

    private static final String ISSUER_SSO = "http://sso.test/realms/minibank";
    private static final ClientAndServer identityProvider = ClientAndServer.startClientAndServer(0);
    private static RSAKey chiaveIdp;

    @BeforeAll
    static void pubblicaLeChiavi() throws Exception {
        chiaveIdp = new RSAKeyGenerator(2048).keyID("chiave-idp").generate();
        identityProvider.when(request().withPath("/realms/minibank/protocol/openid-connect/certs"))
                .respond(response().withHeader("Content-Type", "application/json")
                        // Solo la parte PUBBLICA della chiave: è ciò che pubblica un identity provider
                        .withBody(new JWKSet(chiaveIdp.toPublicJWK()).toString()));
    }

    @DynamicPropertySource
    static void identityProvider(DynamicPropertyRegistry registry) {
        registry.add("minibank.sso.jwk-set-uri", () -> "http://localhost:" + identityProvider.getLocalPort()
                + "/realms/minibank/protocol/openid-connect/certs");
    }

    @AfterAll
    static void ferma() {
        identityProvider.stop();
    }

    @Autowired
    private MockMvc mockMvc;

    /** Un access token come quelli di Keycloak: ruoli in realm_access.roles, nome in preferred_username. */
    private static String tokenSso(RSAKey chiave, String issuer, String audience, List<String> ruoli) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject("3f1c9a7e-uuid-di-keycloak")
                .audience(List.of(audience, "account"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plus(Duration.ofMinutes(5)))
                .claim("preferred_username", "mario.operatore")
                .claim("realm_access", Map.of("roles", ruoli))
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(chiave.getKeyID()).build();
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(chiave)))
                .encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    private void conToken(String token, String path, int statusAtteso) throws Exception {
        mockMvc.perform(get(path).header("Authorization", "Bearer " + token)).andExpect(status().is(statusAtteso));
    }

    @Test
    void unOperatoreDallSsoAccedeAlBackoffice() throws Exception {
        String token = tokenSso(chiaveIdp, ISSUER_SSO, "minibank-api", List.of("OPERATORE", "default-roles-minibank"));
        conToken(token, "/api/v1/clienti", 200);
    }

    @Test
    void unDipendenteSenzaRuoloOperatoreNonAccede() throws Exception {
        String token = tokenSso(chiaveIdp, ISSUER_SSO, "minibank-api", List.of("default-roles-minibank"));
        conToken(token, "/api/v1/clienti", 403);
    }

    @Test
    void dallSsoNonSiEntraComeCliente() throws Exception {
        // Anche se qualcuno assegnasse per errore il ruolo CLIENTE in Keycloak, il converter lo ignora
        String token = tokenSso(chiaveIdp, ISSUER_SSO, "minibank-api", List.of("CLIENTE"));
        conToken(token, "/api/v1/me", 403);
    }

    @Test
    void tokenEmessoPerUnAltraApplicazioneRifiutato() throws Exception {
        String token = tokenSso(chiaveIdp, ISSUER_SSO, "portale-hr", List.of("OPERATORE"));
        conToken(token, "/api/v1/clienti", 401);
    }

    @Test
    void tokenFirmatoDaUnaChiaveNonPubblicataRifiutato() throws Exception {
        RSAKey chiaveFalsa = new RSAKeyGenerator(2048).keyID("chiave-idp").generate(); // stesso kid, chiave diversa
        conToken(tokenSso(chiaveFalsa, ISSUER_SSO, "minibank-api", List.of("OPERATORE")), "/api/v1/clienti", 401);
    }

    @Test
    void emittenteSconosciutoRifiutato() throws Exception {
        conToken(tokenSso(chiaveIdp, "http://sso.altra-azienda/realms/x", "minibank-api", List.of("OPERATORE")),
                "/api/v1/clienti", 401);
    }
}
