package com.example.minibank.controller.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Modello della <b>request</b> per registrare o aggiornare un cliente.
 * <p>
 * <b>Validazione sintattica</b> (lezione 04): le annotazioni di Bean Validation descrivono
 * com'è fatto un dato corretto; {@code @Valid} le fa controllare a Spring prima del metodo.
 * <p>
 * <b>Documentazione</b> (lezione 05): {@code @Schema} aggiunge descrizione ed esempio a ogni campo.
 * springdoc legge anche i vincoli di validazione: {@code @NotBlank} diventa "required",
 * {@code @Size} diventa maxLength, {@code @Pattern} diventa pattern nella specifica.
 */
@Schema(description = "Dati anagrafici di un cliente")
public record ClienteRequest(

        @Schema(description = "Nome", example = "Mario")
        @NotBlank(message = "il nome è obbligatorio")
        @Size(max = 100, message = "il nome può avere al massimo 100 caratteri")
        String nome,

        @Schema(description = "Cognome", example = "Rossi")
        @NotBlank(message = "il cognome è obbligatorio")
        @Size(max = 100, message = "il cognome può avere al massimo 100 caratteri")
        String cognome,

        @Schema(description = "Codice fiscale (16 caratteri, maiuscolo)", example = "RSSMRA90E14F205X")
        @NotBlank(message = "il codice fiscale è obbligatorio")
        @Pattern(regexp = "^[A-Z]{6}\\d{2}[A-Z]\\d{2}[A-Z]\\d{3}[A-Z]$",
                message = "il codice fiscale deve avere 16 caratteri nel formato RSSMRA90E14F205X")
        String codiceFiscale,

        @Schema(description = "Email, unica tra i clienti", example = "mario.rossi@example.com")
        @NotBlank(message = "l'email è obbligatoria")
        @Email(message = "l'email non è valida")
        String email,

        @Schema(description = "Data di nascita: il cliente deve essere maggiorenne", example = "1990-05-14")
        @NotNull(message = "la data di nascita è obbligatoria")
        @Past(message = "la data di nascita deve essere nel passato")
        LocalDate dataNascita,

        @Schema(description = "Città di residenza (facoltativa)", example = "Milano")
        @Size(max = 100, message = "la città può avere al massimo 100 caratteri")
        String citta
) {
}
