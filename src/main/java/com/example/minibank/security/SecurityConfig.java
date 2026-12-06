package com.example.minibank.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationManagerResolver;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * La sicurezza di MiniBank.
 * <p>
 * <b>Lezione 14</b>: regole per URL e ruolo, {@code @PreAuthorize} sui dati, BCrypt, 401/403 in JSON.
 * <p>
 * <b>Lezione 16</b>: i token possono arrivare da due emittenti (MiniBank per i clienti, Keycloak per i dipendenti):
 * il {@code risolutoreEmittenti} ({@link EmittentiTokenConfig}) sceglie come verificarli.
 * <p>
 * <b>Lezione 15</b>: al posto di HTTP Basic, MiniBank è un <b>resource server</b> OAuth2:
 * <ul>
 *   <li>il login ({@code POST /api/v1/auth/token}) verifica username e password <b>una volta</b> e restituisce un JWT;</li>
 *   <li>ogni altra richiesta porta {@code Authorization: Bearer <token>}: il filtro verifica firma e scadenza
 *       e ricava utente e ruoli dai claim, senza sessione e senza interrogare il database.</li>
 * </ul>
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, RisposteErroreSicurezza risposteErrore,
                                                   AuthenticationManagerResolver<HttpServletRequest> risolutoreEmittenti)
            throws Exception {
        http
                // Lezione 17: CORS gestito da Spring Security (usa il bean CorsConfigurationSource di CorsConfig).
                // Deve stare qui: il preflight OPTIONS arriva senza token e non deve essere respinto con 401.
                .cors(Customizer.withDefaults())
                .sessionManagement(sessioni -> sessioni.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                // Lezione 15: token JWT nell'header Authorization (Bearer) invece di HTTP Basic.
                // Lezione 16: più emittenti, ognuno con le sue chiavi e le sue regole sui ruoli.
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .authenticationManagerResolver(risolutoreEmittenti)
                        .authenticationEntryPoint(risposteErrore))
                .exceptionHandling(errori -> errori
                        .authenticationEntryPoint(risposteErrore)
                        .accessDeniedHandler(risposteErrore))
                .authorizeHttpRequests(richieste -> richieste
                        // --- Pubblico
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**", "/error").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/banca", "/api/v1/prodotti/**", "/api/v1/cambi/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/registrazione", "/api/v1/auth/token").permitAll()

                        // --- Actuator (lezione 23): stato e info pubblici (i dettagli solo agli operatori),
                        //     metriche per Prometheus pubbliche ma su una porta interna (management.server.port),
                        //     tutto il resto (metrics, loggers...) solo agli operatori
                        .requestMatchers(HttpMethod.GET, "/actuator/health/**", "/actuator/info", "/actuator/prometheus").permitAll()
                        .requestMatchers("/actuator/**").hasRole("OPERATORE")

                        // --- Solo operatori della banca
                        .requestMatchers("/api/v1/clienti/**").hasRole("OPERATORE")
                        .requestMatchers(HttpMethod.GET, "/api/v1/conti").hasRole("OPERATORE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/conti/*/versamenti").hasRole("OPERATORE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/prodotti/**").hasRole("OPERATORE")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/prodotti/**").hasRole("OPERATORE")
                        .requestMatchers("/api/v1/operazioni/**").hasRole("OPERATORE")

                        // --- Clienti: la propria area
                        .requestMatchers("/api/v1/me/**").hasRole("CLIENTE")

                        // --- Il resto: autenticati, poi @PreAuthorize sul singolo conto
                        .anyRequest().authenticated());
        return http.build();
    }

    /**
     * Dal claim {@code "ruoli": ["CLIENTE"]} del token alle authority {@code ROLE_CLIENTE} di Spring Security,
     * così {@code hasRole(...)} e {@code @PreAuthorize} funzionano esattamente come nella lezione 14.
     */
    static JwtAuthenticationConverter ruoliDalToken() {
        JwtGrantedAuthoritiesConverter ruoli = new JwtGrantedAuthoritiesConverter();
        ruoli.setAuthoritiesClaimName(TokenService.CLAIM_RUOLI);
        ruoli.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(ruoli);
        return converter;
    }

    /**
     * Usato solo dal login: username/password verificati con il nostro {@link UtenteDetailsService} e BCrypt.
     */
    @Bean
    public AuthenticationManager authenticationManager(UserDetailsService userDetailsService, PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }

    /** BCrypt: lento di proposito e con "sale" casuale (lezione 14). */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
