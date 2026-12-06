package com.example.minibank.service.mapper;

import com.example.minibank.controller.model.ClienteRequest;
import com.example.minibank.controller.model.ClienteResponse;
import com.example.minibank.repository.model.ClienteEntity;
import com.example.minibank.service.dto.ClienteDto;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Il mapper generato è una classe normale: si può testare senza avviare Spring.
 */
class ClienteMapperTest {

    private final ClienteMapper mapper = Mappers.getMapper(ClienteMapper.class);

    @Test
    void daRequestADtoSenzaIdNeDataRegistrazione() {
        ClienteRequest request = new ClienteRequest("Mario", "Rossi", "RSSMRA90E14F205X",
                "mario.rossi@example.com", LocalDate.of(1990, 5, 14), "Milano");

        ClienteDto dto = mapper.toDto(request);

        assertThat(dto.id()).isNull();
        assertThat(dto.dataRegistrazione()).isNull();
        assertThat(dto.codiceFiscale()).isEqualTo("RSSMRA90E14F205X");
    }

    @Test
    void laResponseHaCampiRinominatiECalcolati() {
        LocalDate nascita = LocalDate.now().minusYears(30);
        ClienteDto dto = new ClienteDto(7L, "Mario", "Rossi", "RSSMRA90E14F205X",
                "mario.rossi@example.com", nascita, "Milano", LocalDateTime.of(2026, 10, 1, 9, 30));

        ClienteResponse response = mapper.toResponse(dto);

        assertThat(response.clienteDal()).isEqualTo(LocalDate.of(2026, 10, 1)); // nome diverso + conversione
        assertThat(response.nominativo()).isEqualTo("Mario Rossi");            // expression
        assertThat(response.eta()).isEqualTo(30);                              // metodo di supporto
    }

    @Test
    void aggiornaNonToccaIdEDataRegistrazione() {
        ClienteEntity entity = new ClienteEntity();
        entity.setId(1L);
        LocalDateTime registrato = LocalDateTime.of(2026, 1, 1, 0, 0);
        entity.setDataRegistrazione(registrato);

        mapper.aggiorna(entity, new ClienteDto(99L, "Anna", "Bianchi", "BNCNNA85M41L219K",
                "anna@example.com", LocalDate.of(1985, 8, 1), "Torino", null));

        assertThat(entity.getId()).isEqualTo(1L);
        assertThat(entity.getDataRegistrazione()).isEqualTo(registrato);
        assertThat(entity.getCognome()).isEqualTo("Bianchi");
    }
}
