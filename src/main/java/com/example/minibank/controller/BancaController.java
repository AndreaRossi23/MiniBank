package com.example.minibank.controller;

import com.example.minibank.config.MiniBankProperties;
import com.example.minibank.controller.model.BancaResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Lezione 08: mostra la configurazione che l'applicazione sta usando davvero.
 * Utile per verificare che il profilo giusto sia attivo (dev dall'IDE, docker in compose, ...).
 * <p>
 * {@link Environment} è l'oggetto di Spring che conosce profili e property.
 */
@Tag(name = "Banca", description = "Informazioni sulla banca")
@RestController
@RequestMapping("/api/v1/banca")
@RequiredArgsConstructor
public class BancaController {

    private final MiniBankProperties properties;
    private final Environment environment;

    @Operation(summary = "Dati della banca e profili attivi")
    @GetMapping
    public BancaResponse info() {
        MiniBankProperties.Banca banca = properties.banca();
        return new BancaResponse(banca.nome(), banca.abi(), banca.cab(),
                properties.clienti().etaMinima(), profiliInUso());
    }

    /**
     * Se nessun profilo è stato attivato esplicitamente, Spring usa quelli di default
     * ({@code spring.profiles.default: dev}): getActiveProfiles() in quel caso è vuoto.
     */
    private List<String> profiliInUso() {
        String[] attivi = environment.getActiveProfiles();
        return List.of(attivi.length > 0 ? attivi : environment.getDefaultProfiles());
    }
}
