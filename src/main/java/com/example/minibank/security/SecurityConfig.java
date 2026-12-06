package com.example.minibank.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * La sicurezza di MiniBank (lezione 14).
 * <p>
 * <b>Autenticazione</b> ("chi sei?"): HTTP Basic con utenti e hash BCrypt dal database ({@link UtenteDetailsService}).
 * Nella lezione 15 Basic sarà sostituito da token JWT.
 * <p>
 * <b>Autorizzazione</b> ("cosa puoi fare?") su due livelli:
 * <ol>
 *   <li>per <b>URL e ruolo</b>, qui sotto: una regola per gruppo di endpoint, la prima che corrisponde vince;</li>
 *   <li>per <b>dato</b>, con {@code @PreAuthorize} sui metodi ({@code @EnableMethodSecurity}): "il conto è tuo?".</li>
 * </ol>
 * Principio del <b>minimo privilegio</b>: ciò che non è esplicitamente permesso richiede almeno l'autenticazione.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, RisposteErroreSicurezza risposteErrore) throws Exception {
        http
                // API REST senza sessione: ogni richiesta porta le sue credenziali, il server non ricorda nulla
                .sessionManagement(sessioni -> sessioni.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // CSRF protegge le applicazioni che si autenticano con un cookie di sessione.
                // Qui non ci sono cookie (le credenziali sono in un header): CSRF non serve.
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(basic -> basic.authenticationEntryPoint(risposteErrore))
                .exceptionHandling(errori -> errori
                        .authenticationEntryPoint(risposteErrore)
                        .accessDeniedHandler(risposteErrore))
                .authorizeHttpRequests(richieste -> richieste
                        // --- Pubblico: documentazione, informazioni, catalogo, convertitore, registrazione online
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**", "/error").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/banca", "/api/v1/prodotti/**", "/api/v1/cambi/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/registrazione").permitAll()

                        // --- Solo operatori della banca
                        .requestMatchers("/api/v1/clienti/**").hasRole("OPERATORE")
                        .requestMatchers(HttpMethod.GET, "/api/v1/conti").hasRole("OPERATORE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/conti/*/versamenti").hasRole("OPERATORE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/prodotti/**").hasRole("OPERATORE")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/prodotti/**").hasRole("OPERATORE")

                        // --- Clienti: la propria area
                        .requestMatchers("/api/v1/me/**").hasRole("CLIENTE")

                        // --- Tutto il resto (dettaglio conto, movimenti, bonifici): autenticati,
                        //     poi @PreAuthorize controlla che il conto sia dell'utente
                        .anyRequest().authenticated());
        return http.build();
    }

    /**
     * BCrypt: hash lento di proposito (rende costosi gli attacchi a forza bruta) e con "sale" casuale
     * (la stessa password produce hash diversi). Mai salvare password in chiaro o con hash veloci (MD5, SHA-1).
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
