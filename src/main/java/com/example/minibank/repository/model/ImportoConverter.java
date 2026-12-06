package com.example.minibank.repository.model;

import com.example.minibank.domain.Importo;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.math.BigDecimal;

/** {@link Importo} (lezione 00) ↔ colonna {@code NUMERIC(15,2)}. */
@Converter(autoApply = true)
public class ImportoConverter implements AttributeConverter<Importo, BigDecimal> {

    @Override
    public BigDecimal convertToDatabaseColumn(Importo importo) {
        return importo == null ? null : importo.valore();
    }

    @Override
    public Importo convertToEntityAttribute(BigDecimal valore) {
        return valore == null ? null : new Importo(valore);
    }
}
