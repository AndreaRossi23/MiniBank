package com.example.minibank.repository.model;

import com.example.minibank.domain.Iban;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Un {@link AttributeConverter} insegna a JPA a salvare un tipo "nostro" in una colonna.
 * <p>
 * Così le entity usano il value object {@link Iban} della lezione 00 (sempre valido, mai una
 * stringa qualsiasi) e il database vede un semplice {@code VARCHAR}.
 * {@code autoApply = true}: vale per tutti i campi di tipo Iban, senza annotarli uno per uno.
 */
@Converter(autoApply = true)
public class IbanConverter implements AttributeConverter<Iban, String> {

    @Override
    public String convertToDatabaseColumn(Iban iban) {
        return iban == null ? null : iban.valore();
    }

    @Override
    public Iban convertToEntityAttribute(String valore) {
        return valore == null ? null : Iban.di(valore);
    }
}
