package com.example.minibank.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Informazioni generali della specifica OpenAPI (titolo, versione, descrizione).
 * <p>
 * {@code @Configuration} + {@code @Bean}: invece di annotare una classe con {@code @Component},
 * si scrive un metodo che crea l'oggetto e Spring lo registra come bean. Si usa per configurare
 * oggetti di librerie esterne, che non possiamo annotare.
 */
@Configuration
public class OpenApiConfig {

    private static final String SCHEMA_SICUREZZA = "minibank";

    @Bean
    public OpenAPI miniBankOpenApi() {
        return new OpenAPI()
                // Lezione 15: il pulsante "Authorize" della Swagger UI chiede il token JWT (ottenuto da /api/v1/auth/token)
                .components(new Components().addSecuritySchemes(SCHEMA_SICUREZZA,
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(SCHEMA_SICUREZZA))
                .info(new Info()
                .title("MiniBank API")
                .version("v1")
                .description("""
                        API dell'home banking **MiniBank**, progetto DEMO del Percorso Java & Spring Boot.

                        Tutti gli errori hanno lo stesso formato (`ApiErrorResponse`) con un campo `code` stabile,
                        da usare nel codice del client al posto del messaggio.""")
                .contact(new Contact().name("Docenti del Percorso Java & Spring Boot")));
    }
}
