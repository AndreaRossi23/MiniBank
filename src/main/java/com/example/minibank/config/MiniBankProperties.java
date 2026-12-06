package com.example.minibank.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.util.List;

/**
 * Tutta la configurazione di MiniBank (prefisso {@code minibank.*}) in un unico oggetto <b>tipizzato</b>.
 * <p>
 * Rispetto a {@code @Value("${...}")} sparsi nel codice:
 * <ul>
 *   <li>un solo posto in cui vedere <i>tutte</i> le impostazioni dell'applicazione;</li>
 *   <li>tipi veri ({@code int}, {@link URI}, record annidati) invece di stringhe;</li>
 *   <li>{@code @Validated}: se un valore manca o è sbagliato l'applicazione <b>non parte</b>
 *       e spiega quale property correggere (fail-fast). Meglio all'avvio che alle 3 di notte;</li>
 *   <li>autocompletamento nell'IDE grazie a {@code spring-boot-configuration-processor}.</li>
 * </ul>
 * I valori arrivano da {@code application.yml}, dai file di profilo e dalle variabili d'ambiente
 * (es. {@code MINIBANK_ANTIRICICLAGGIO_BASEURL} → {@code minibank.antiriciclaggio.base-url}).
 */
@Validated
@ConfigurationProperties(prefix = "minibank")
public record MiniBankProperties(

        @Valid @NotNull Banca banca,

        @Valid @NotNull Clienti clienti,

        @Valid @NotNull Bonifici bonifici,

        @Valid @NotNull Antiriciclaggio antiriciclaggio,

        @Valid @NotNull Resilienza resilienza,

        @Valid @NotNull Jwt jwt,

        @Valid @NotNull Sso sso,

        @Valid @NotNull Cors cors,

        @Valid @NotNull Cache cache,

        @Valid @NotNull Canone canone,

        @Valid @NotNull Estratti estratti,

        @Valid @NotNull Antifrode antifrode
) {

    /** Dati identificativi della banca, usati per generare gli IBAN dei conti. */
    public record Banca(
            @NotBlank String nome,
            @Pattern(regexp = "\\d{5}", message = "l'ABI deve essere di 5 cifre") String abi,
            @Pattern(regexp = "\\d{5}", message = "il CAB deve essere di 5 cifre") String cab
    ) {
    }

    /** Regole sui clienti. */
    public record Clienti(
            @Min(value = 18, message = "per legge l'età minima non può essere inferiore a 18")
            @Max(120) int etaMinima
    ) {
    }

    /** Regole sui bonifici (lezione 09). */
    public record Bonifici(
            @NotNull @DecimalMin(value = "0.01", message = "il massimale deve essere positivo")
            BigDecimal importoMassimo
    ) {
    }

    /**
     * Politica di retry verso i servizi esterni (lezione 12), letta da {@code @Retryable} con i placeholder
     * {@code ${minibank.resilienza.*}}. Validarla qui fa fallire l'avvio se è sbagliata.
     */
    public record Resilienza(
            @Min(value = 0, message = "i tentativi non possono essere negativi") @Max(5) int tentativi,
            @Min(value = 0) @Max(10_000) long attesaMs
    ) {
    }

    /**
     * Token JWT (lezione 15). La chiave è un segreto: in produzione SOLO da variabile d'ambiente
     * ({@code MINIBANK_JWT_SECRET}), mai nel repository.
     */
    public record Jwt(
            @NotBlank(message = "indicare la chiave di firma dei token (Base64, almeno 32 byte)") String secret,
            @NotBlank String issuer,
            @NotNull Duration durata
    ) {
        @Override
        public String toString() {
            return "Jwt[issuer=" + issuer + ", durata=" + durata + "]"; // il segreto non si stampa
        }
    }

    /**
     * Single Sign-On dei dipendenti con un identity provider OAuth2/OIDC, es. Keycloak (lezione 16).
     *
     * @param issuer    valore atteso del claim {@code iss} (l'indirizzo "pubblico" del realm)
     * @param jwkSetUri da dove scaricare le chiavi pubbliche per verificare le firme
     * @param audience  valore che deve comparire nel claim {@code aud}: il token è stato emesso per noi
     */
    public record Sso(
            @NotBlank String issuer,
            @NotNull URI jwkSetUri,
            @NotBlank String audience
    ) {
    }

    /** Frontend autorizzati a chiamare le API dal browser (lezione 17), es. http://localhost:4200. */
    public record Cors(@NotNull List<String> originiConsentite) {
    }

    /** Durata dei dati in cache (lezione 18). */
    public record Cache(@NotNull Duration tassi, @NotNull Duration catalogo) {
    }

    /**
     * Canone mensile dei conti (lezione 18).
     *
     * @param cron quando addebitarlo, sintassi cron di Spring: secondi minuti ore giorno mese giorno-settimana
     * @param zona fuso orario del cron (senza, vale quello del server: in un container spesso UTC)
     */
    public record Canone(
            @NotNull @DecimalMin("0.00") BigDecimal importo,
            @NotBlank String cron,
            @NotBlank String zona
    ) {
    }

    /** Generazione asincrona degli estratti conto (lezione 18). Il ritardo simula un'elaborazione lunga. */
    public record Estratti(@NotNull Duration ritardoSimulato) {
    }

    /**
     * Regole dell'antifrode (lezione 20).
     *
     * @param sogliaImporto                 un singolo bonifico da questo importo in su viene segnalato
     * @param massimoBonificiNellaFinestra  quanti bonifici dallo stesso conto sono "normali" nella finestra
     * @param finestra                      l'intervallo di tempo considerato, es. 1m
     */
    public record Antifrode(
            @NotNull @DecimalMin("0.01") BigDecimal sogliaImporto,
            @Min(1) int massimoBonificiNellaFinestra,
            @NotNull Duration finestra
    ) {
    }

    /** Servizio esterno di verifica antiriciclaggio (lezione 07). */
    public record Antiriciclaggio(
            @NotNull(message = "indicare l'indirizzo del servizio antiriciclaggio") URI baseUrl
    ) {
    }
}
