package com.example.minibank.controller.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Registrazione online all'home banking (lezione 14): dati anagrafici + credenziali scelte dal cliente.
 * <p>
 * {@code @Valid} sul campo annidato: la validazione "scende" dentro {@link ClienteRequest}
 * e ne controlla tutti i vincoli (lezione 04).
 */
@Schema(description = "Registrazione di un nuovo cliente all'home banking")
public record RegistrazioneRequest(

        @Valid
        @NotNull(message = "i dati anagrafici sono obbligatori")
        ClienteRequest datiAnagrafici,

        @Schema(example = "mario.rossi")
        @NotBlank(message = "lo username è obbligatorio")
        @Pattern(regexp = "[a-z0-9._-]{4,30}", message = "lo username: da 4 a 30 caratteri tra lettere minuscole, cifre, '.', '_' e '-'")
        String username,

        @Schema(example = "Password#Sicura2026")
        @NotBlank(message = "la password è obbligatoria")
        @Size(min = 10, max = 72, message = "la password deve avere tra 10 e 72 caratteri")
        @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9]).*$",
                message = "la password deve contenere maiuscole, minuscole, cifre e un simbolo")
        String password
) {

    /** Mai la password nei log o nei messaggi di errore. */
    @Override
    public String toString() {
        return "RegistrazioneRequest[username=" + username + "]";
    }
}
