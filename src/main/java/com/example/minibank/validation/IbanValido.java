package com.example.minibank.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Vincolo di validazione <b>personalizzato</b>: si usa come {@code @NotBlank} o {@code @Email},
 * ma la regola è nostra (formato italiano e cifre di controllo mod 97, lezione 00).
 * <p>
 * Si compone di due parti: questa annotazione e il {@link IbanValidoValidator} che contiene la logica.
 * Un valore {@code null} è considerato valido: per renderlo obbligatorio si aggiunge {@code @NotBlank}.
 */
@Documented
@Constraint(validatedBy = IbanValidoValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface IbanValido {

    String message() default "l'IBAN non è valido";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
