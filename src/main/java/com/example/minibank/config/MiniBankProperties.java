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

        @Valid @NotNull Antiriciclaggio antiriciclaggio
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

    /** Servizio esterno di verifica antiriciclaggio (lezione 07). */
    public record Antiriciclaggio(
            @NotNull(message = "indicare l'indirizzo del servizio antiriciclaggio") URI baseUrl
    ) {
    }
}
