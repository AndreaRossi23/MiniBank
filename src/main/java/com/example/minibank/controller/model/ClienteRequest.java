package com.example.minibank.controller.model;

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
 * com'è fatto un dato corretto. Con {@code @Valid} nel controller, Spring controlla tutto
 * <i>prima</i> di entrare nel metodo e, se qualcosa non va, risponde 400 con l'elenco dei campi sbagliati.
 * <p>
 * Le regole di <b>business</b> (codice fiscale già registrato, cliente minorenne) non stanno qui:
 * le controlla il service, perché richiedono il database o una decisione della banca.
 */
public record ClienteRequest(

        @NotBlank(message = "il nome è obbligatorio")
        @Size(max = 100, message = "il nome può avere al massimo 100 caratteri")
        String nome,

        @NotBlank(message = "il cognome è obbligatorio")
        @Size(max = 100, message = "il cognome può avere al massimo 100 caratteri")
        String cognome,

        @NotBlank(message = "il codice fiscale è obbligatorio")
        @Pattern(regexp = "^[A-Z]{6}\\d{2}[A-Z]\\d{2}[A-Z]\\d{3}[A-Z]$",
                message = "il codice fiscale deve avere 16 caratteri nel formato RSSMRA90E14F205X")
        String codiceFiscale,

        @NotBlank(message = "l'email è obbligatoria")
        @Email(message = "l'email non è valida")
        String email,

        @NotNull(message = "la data di nascita è obbligatoria")
        @Past(message = "la data di nascita deve essere nel passato")
        LocalDate dataNascita,

        @Size(max = 100, message = "la città può avere al massimo 100 caratteri")
        String citta
) {
}
