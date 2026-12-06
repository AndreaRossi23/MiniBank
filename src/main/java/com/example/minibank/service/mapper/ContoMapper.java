package com.example.minibank.service.mapper;

import com.example.minibank.controller.model.BonificoResponse;
import com.example.minibank.controller.model.ContoResponse;
import com.example.minibank.controller.model.MovimentoResponse;
import com.example.minibank.domain.Iban;
import com.example.minibank.domain.Importo;
import com.example.minibank.repository.model.ContoEntity;
import com.example.minibank.repository.model.ContoRiepilogo;
import com.example.minibank.repository.model.MovimentoEntity;
import com.example.minibank.service.dto.ContoDto;
import com.example.minibank.service.dto.EsitoBonifico;
import com.example.minibank.service.dto.MovimentoDto;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

import java.math.BigDecimal;

/**
 * Mapper di conti, movimenti e bonifici. Come nella lezione 03: interfaccia, implementazione generata.
 * <p>
 * Novità: i value object del dominio ({@link Iban}, {@link Importo}) nel JSON diventano
 * stringa e numero. MapStruct usa i metodi {@code default} qui sotto ogni volta che incontra
 * quella conversione di tipo, in tutti i metodi del mapper.
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ContoMapper {

    /** "cliente.id" e "cliente.nome": MapStruct naviga le relazioni (dentro una transazione, perché il cliente è LAZY). */
    @Mapping(target = "clienteId", source = "cliente.id")
    @Mapping(target = "intestatario", expression = "java(entity.getCliente().getNome() + \" \" + entity.getCliente().getCognome())")
    ContoDto toDto(ContoEntity entity);

    @Mapping(target = "dataApertura", ignore = true) // la projection non la legge: serve solo per la lista
    ContoDto toDto(ContoRiepilogo riepilogo);

    MovimentoDto toDto(MovimentoEntity entity);

    ContoResponse toResponse(ContoDto dto);

    MovimentoResponse toResponse(MovimentoDto dto);

    BonificoResponse toResponse(EsitoBonifico esito);

    default String ibanToString(Iban iban) {
        return iban == null ? null : iban.valore();
    }

    default BigDecimal importoToBigDecimal(Importo importo) {
        return importo == null ? null : importo.valore();
    }
}
