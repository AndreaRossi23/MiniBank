package com.example.minibank.service.mapper;

import com.example.minibank.controller.model.ClienteRequest;
import com.example.minibank.controller.model.ClienteResponse;
import com.example.minibank.repository.model.ClienteEntity;
import com.example.minibank.service.dto.ClienteDto;
import org.springframework.stereotype.Component;

/**
 * Conversioni tra i modelli dei tre livelli, scritte <b>a mano</b>.
 * <p>
 * Funziona, ma è codice ripetitivo e fragile: se aggiungi un campo e dimentichi di copiarlo
 * qui, nessuno te lo segnala. Nella lezione 03 questa classe diventerà un'interfaccia
 * MapStruct con gli stessi metodi, e il resto del codice non cambierà.
 */
@Component
public class ClienteMapper {

    public ClienteDto toDto(ClienteRequest request) {
        return new ClienteDto(null, request.nome(), request.cognome(), request.codiceFiscale(),
                request.email(), request.dataNascita(), request.citta(), null);
    }

    public ClienteDto toDto(ClienteEntity entity) {
        return new ClienteDto(entity.getId(), entity.getNome(), entity.getCognome(), entity.getCodiceFiscale(),
                entity.getEmail(), entity.getDataNascita(), entity.getCitta(), entity.getDataRegistrazione());
    }

    public ClienteEntity toEntity(ClienteDto dto) {
        ClienteEntity entity = new ClienteEntity();
        aggiorna(entity, dto);
        return entity;
    }

    /** Copia i dati del DTO su un'entity esistente (usato dall'update). Id e data di registrazione non si toccano. */
    public void aggiorna(ClienteEntity entity, ClienteDto dto) {
        entity.setNome(dto.nome());
        entity.setCognome(dto.cognome());
        entity.setCodiceFiscale(dto.codiceFiscale());
        entity.setEmail(dto.email());
        entity.setDataNascita(dto.dataNascita());
        entity.setCitta(dto.citta());
    }

    /** La response espone solo la data di registrazione (clienteDal), non l'orario. */
    public ClienteResponse toResponse(ClienteDto dto) {
        return new ClienteResponse(dto.id(), dto.nome(), dto.cognome(), dto.codiceFiscale(), dto.email(),
                dto.dataNascita(), dto.citta(),
                dto.dataRegistrazione() == null ? null : dto.dataRegistrazione().toLocalDate());
    }
}
