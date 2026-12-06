package com.example.minibank.controller;

import com.example.minibank.controller.api.ClienteApi;
import com.example.minibank.controller.model.ClienteRequest;
import com.example.minibank.controller.model.ClienteResponse;
import com.example.minibank.service.ClienteService;
import com.example.minibank.service.dto.ClienteDto;
import com.example.minibank.service.mapper.ClienteMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

/**
 * API dell'anagrafica clienti.
 * <p>
 * <b>Lezione 05:</b> path, validazione e documentazione OpenAPI sono passati nell'interfaccia
 * {@link ClienteApi}. Qui resta solo il codice che lavora: Spring legge le annotazioni
 * dell'interfaccia implementata ({@code @GetMapping}, {@code @PathVariable}, {@code @Valid}, ...).
 */
@RestController
@RequiredArgsConstructor
public class ClienteController implements ClienteApi {

    private final ClienteService clienteService;
    private final ClienteMapper clienteMapper;

    @Override
    public ResponseEntity<ClienteResponse> registra(ClienteRequest request) {
        ClienteDto cliente = clienteService.registra(clienteMapper.toDto(request));
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(cliente.id())
                .toUri();
        return ResponseEntity.created(location).body(clienteMapper.toResponse(cliente));
    }

    @Override
    public List<ClienteResponse> elenco() {
        return clienteService.elenco().stream().map(clienteMapper::toResponse).toList();
    }

    @Override
    public ClienteResponse trova(Long id) {
        return clienteMapper.toResponse(clienteService.trova(id));
    }

    @Override
    public List<ClienteResponse> cerca(String cognome, String citta) {
        return clienteService.cerca(cognome, citta).stream().map(clienteMapper::toResponse).toList();
    }

    @Override
    public ClienteResponse aggiorna(Long id, ClienteRequest request) {
        return clienteMapper.toResponse(clienteService.aggiorna(id, clienteMapper.toDto(request)));
    }

    @Override
    public ResponseEntity<Void> elimina(Long id) {
        clienteService.elimina(id);
        return ResponseEntity.noContent().build();
    }
}
