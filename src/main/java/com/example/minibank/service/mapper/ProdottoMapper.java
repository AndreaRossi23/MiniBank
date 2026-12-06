package com.example.minibank.service.mapper;

import com.example.minibank.controller.model.ProdottoRequest;
import com.example.minibank.controller.model.ProdottoResponse;
import com.example.minibank.repository.model.ProdottoDocument;
import com.example.minibank.service.dto.ProdottoDto;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/** MapStruct funziona con i documenti Mongo esattamente come con le entity JPA. */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ProdottoMapper {

    @Mapping(target = "attivo", constant = "true")
    @Mapping(target = "dataModifica", ignore = true)
    ProdottoDto toDto(ProdottoRequest request);

    ProdottoDto toDto(ProdottoDocument documento);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "dataCreazione", ignore = true)
    @Mapping(target = "dataModifica", ignore = true)
    ProdottoDocument toDocument(ProdottoDto dto);

    ProdottoResponse toResponse(ProdottoDto dto);
}
