package com.example.minibank.validation;

import com.example.minibank.domain.Iban;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/** La logica di {@link IbanValido}: riusa le regole del value object {@link Iban}. */
public class IbanValidoValidator implements ConstraintValidator<IbanValido, String> {

    @Override
    public boolean isValid(String valore, ConstraintValidatorContext context) {
        if (valore == null) {
            return true;
        }
        try {
            Iban.di(valore);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
