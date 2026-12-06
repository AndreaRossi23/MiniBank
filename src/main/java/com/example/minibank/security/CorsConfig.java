package com.example.minibank.security;

import com.example.minibank.config.MiniBankProperties;
import com.example.minibank.logging.CorrelationIdFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.time.Duration;
import java.util.List;

/**
 * <b>CORS</b> (lezione 17): quali siti web possono chiamare le API di MiniBank dal browser.
 * <p>
 * Il browser applica la <i>same-origin policy</i>: una pagina caricata da {@code http://localhost:4200} non può leggere
 * le risposte di {@code http://localhost:8080} (porta diversa = origine diversa), a meno che il server lo consenta
 * con gli header {@code Access-Control-Allow-*}. Per le richieste "non semplici" (JSON, header Authorization) il browser
 * prima manda una richiesta <b>preflight</b> {@code OPTIONS} per chiedere il permesso.
 * <p>
 * CORS protegge gli <b>utenti</b> nel browser, non il server: curl, Postman o Bruno lo ignorano.
 * La protezione delle API resta Spring Security.
 */
@Configuration
public class CorsConfig {

    @Bean
    public CorsConfigurationSource corsConfigurationSource(MiniBankProperties properties) {
        CorsConfiguration regole = new CorsConfiguration();
        // Mai "*" con API autenticate: solo i frontend che conosciamo
        regole.setAllowedOrigins(properties.cors().originiConsentite());
        regole.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        regole.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE, CorrelationIdFilter.HEADER));
        // Header della risposta che il JavaScript può leggere (gli altri restano invisibili)
        regole.setExposedHeaders(List.of(HttpHeaders.LOCATION, CorrelationIdFilter.HEADER));
        // Il token viaggia in un header, non in un cookie: non servono le "credenziali" CORS
        regole.setAllowCredentials(false);
        // Il browser può ricordare la risposta del preflight per un'ora: meno richieste OPTIONS
        regole.setMaxAge(Duration.ofHours(1));

        UrlBasedCorsConfigurationSource sorgente = new UrlBasedCorsConfigurationSource();
        sorgente.registerCorsConfiguration("/api/**", regole);
        return sorgente;
    }
}
