package com.example.minibank.service.mapper;

import com.example.minibank.controller.model.ClienteRequest;
import com.example.minibank.controller.model.ClienteResponse;
import com.example.minibank.repository.model.ClienteEntity;
import com.example.minibank.service.dto.ClienteDto;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;

/**
 * Lo stesso mapper della lezione 02, ma ora è un'<b>interfaccia</b>: l'implementazione
 * ({@code ClienteMapperImpl}) la scrive MapStruct durante la compilazione.
 * Puoi leggerla in {@code target/generated-sources/annotations}.
 * <ul>
 *   <li>{@code componentModel = SPRING}: la classe generata è un bean, si inietta come prima.</li>
 *   <li>{@code unmappedTargetPolicy = ERROR}: se un campo di destinazione resta senza valore
 *       <b>la compilazione fallisce</b>. Il problema del mapper manuale (campo dimenticato
 *       senza che nessuno se ne accorga) sparisce: o lo mappi, o lo ignori esplicitamente.</li>
 * </ul>
 * I campi con lo stesso nome si mappano da soli; serve {@code @Mapping} solo per le eccezioni.
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ClienteMapper {

    /** Id e data di registrazione non arrivano dal client: li assegna MiniBank. */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "dataRegistrazione", ignore = true)
    ClienteDto toDto(ClienteRequest request);

    ClienteDto toDto(ClienteEntity entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "dataRegistrazione", ignore = true)
    @Mapping(target = "conti", ignore = true) // lezione 09: i conti si aprono con le loro API
    ClienteEntity toEntity(ClienteDto dto);

    /** {@code @MappingTarget}: invece di creare un oggetto nuovo, aggiorna quello passato (usato dall'update). */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "dataRegistrazione", ignore = true)
    @Mapping(target = "conti", ignore = true)
    void aggiorna(@MappingTarget ClienteEntity entity, ClienteDto dto);

    /**
     * Esempi di {@code @Mapping}:
     * <ul>
     *   <li><b>nome diverso</b>: {@code dataRegistrazione} (DTO) diventa {@code clienteDal} (response),
     *       convertito da data-ora a sola data con il metodo {@link #soloData};</li>
     *   <li><b>espressione</b>: {@code nominativo} unisce nome e cognome;</li>
     *   <li><b>metodo di supporto</b>: {@code eta} è calcolata dalla data di nascita.</li>
     * </ul>
     */
    @Mapping(target = "clienteDal", source = "dataRegistrazione")
    @Mapping(target = "nominativo", expression = "java(dto.nome() + \" \" + dto.cognome())")
    @Mapping(target = "eta", source = "dataNascita")
    ClienteResponse toResponse(ClienteDto dto);

    /** MapStruct usa questo metodo ogni volta che deve convertire LocalDateTime → LocalDate. */
    default LocalDate soloData(LocalDateTime dataOra) {
        return dataOra == null ? null : dataOra.toLocalDate();
    }

    /** ... e questo per LocalDate → Integer (l'età in anni compiuti). */
    default Integer eta(LocalDate dataNascita) {
        return dataNascita == null ? null : Period.between(dataNascita, LocalDate.now()).getYears();
    }
}
