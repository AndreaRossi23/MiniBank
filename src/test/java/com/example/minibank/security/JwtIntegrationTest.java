package com.example.minibank.security;

import com.example.minibank.repository.UtenteRepository;
import com.example.minibank.repository.model.UtenteEntity;
import com.example.minibank.support.TestDiIntegrazione;
import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.spec.SecretKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * I token JWT (lezione 15): cosa contengono e, soprattutto, quali token il server deve <b>rifiutare</b>.
 */
@TestDiIntegrazione
class JwtIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UtenteRepository utenteRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtEncoder jwtEncoder;

    @Autowired
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void operatore() {
        utenteRepository.save(UtenteEntity.operatore("operatore", passwordEncoder.encode("Password#2026")));
    }

    private String login() throws Exception {
        String risposta = mockMvc.perform(post("/api/v1/auth/token").contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"username\": \"operatore\", \"password\": \"Password#2026\" }"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.token_type").value("Bearer"))
                .andExpect(jsonPath("$.expires_in").value(900))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(risposta, "$.access_token");
    }

    private void richiestaCon(String token, int statusAtteso) throws Exception {
        mockMvc.perform(get("/api/v1/clienti").header("Authorization", "Bearer " + token))
                .andExpect(status().is(statusAtteso));
    }

    /** Un token firmato con la NOSTRA chiave, ma con i claim che vogliamo noi. */
    private String tokenFirmato(String issuer, Instant scadenza) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer).subject("operatore")
                .issuedAt(scadenza.minus(Duration.ofMinutes(15))).expiresAt(scadenza)
                .claim(TokenService.CLAIM_RUOLI, List.of("OPERATORE")).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    @Test
    void ilTokenContieneUtenteRuoliEScadenza() throws Exception {
        Jwt jwt = jwtDecoder.decode(login());

        assertThat(jwt.getSubject()).isEqualTo("operatore");
        assertThat(jwt.getClaimAsStringList("ruoli")).containsExactly("OPERATORE");
        assertThat(jwt.hasClaim("cliente_id")).isFalse();
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    void conIlTokenSiAccedeAlleApi() throws Exception {
        richiestaCon(login(), 200);
    }

    @Test
    void tokenScadutoRifiutato() throws Exception {
        richiestaCon(tokenFirmato("minibank", Instant.now().minus(Duration.ofMinutes(5))), 401);
    }

    @Test
    void tokenDiUnAltroEmittenteRifiutato() throws Exception {
        richiestaCon(tokenFirmato("banca-concorrente", Instant.now().plus(Duration.ofMinutes(5))), 401);
    }

    @Test
    void tokenManomessoRifiutato() throws Exception {
        String[] parti = login().split("\\.");
        // Si prova a cambiare il payload (per esempio i ruoli) lasciando la firma originale
        String payloadAlterato = parti[1].substring(0, parti[1].length() - 2) + (parti[1].endsWith("A") ? "BB" : "AA");
        richiestaCon(parti[0] + "." + payloadAlterato + "." + parti[2], 401);
    }

    @Test
    void tokenFirmatoConUnAltraChiaveRifiutato() throws Exception {
        byte[] altraChiave = "una-chiave-diversa-lunga-almeno-32-byte!!".getBytes();
        JwtEncoder encoderEstraneo = new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec(altraChiave, "HmacSHA256")));
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("minibank").subject("operatore")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plus(Duration.ofMinutes(5)))
                .claim(TokenService.CLAIM_RUOLI, List.of("OPERATORE")).build();
        String token = encoderEstraneo.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();

        richiestaCon(token, 401);
    }
}
