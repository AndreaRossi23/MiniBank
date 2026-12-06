package com.example.minibank.controller;

import com.example.minibank.controller.model.ClienteRequest;
import com.example.minibank.controller.model.ClienteResponse;
import com.example.minibank.service.ClienteService;
import com.example.minibank.service.dto.ClienteDto;
import com.example.minibank.service.mapper.ClienteMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

/**
 * API dell'anagrafica clienti. Il controller conosce solo request/response
 * e le converte nel {@link ClienteDto} con cui lavora il service.
 */
@RestController
@RequestMapping("/api/v1/clienti")
@RequiredArgsConstructor
public class ClienteController {

    private final ClienteService clienteService;
    private final ClienteMapper clienteMapper;

    /** POST /api/v1/clienti → 201 Created + header Location con l'URL del nuovo cliente. */
    @PostMapping
    public ResponseEntity<ClienteResponse> registra(@RequestBody ClienteRequest request) {
        ClienteDto cliente = clienteService.registra(clienteMapper.toDto(request));
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(cliente.id())
                .toUri();
        return ResponseEntity.created(location).body(clienteMapper.toResponse(cliente));
    }

    /** GET /api/v1/clienti → 200 OK con la lista (anche vuota). */
    @GetMapping
    public ResponseEntity<List<ClienteResponse>> elenco() {
        return ResponseEntity.ok(clienteService.elenco().stream().map(clienteMapper::toResponse).toList());
    }

    /** GET /api/v1/clienti/{id} → 200 OK se esiste, 404 Not Found altrimenti. */
    @GetMapping("/{id}")
    public ResponseEntity<ClienteResponse> trova(@PathVariable Long id) {
        return clienteService.trova(id)
                .map(clienteMapper::toResponse)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /** GET /api/v1/clienti/search?cognome=ross oppure ?citta=Milano (parametri facoltativi). */
    @GetMapping("/search")
    public ResponseEntity<List<ClienteResponse>> cerca(
            @RequestParam(required = false) String cognome,
            @RequestParam(required = false) String citta) {
        return ResponseEntity.ok(clienteService.cerca(cognome, citta).stream().map(clienteMapper::toResponse).toList());
    }

    /** PUT /api/v1/clienti/{id} → 200 OK con il cliente aggiornato, 404 se non esiste. */
    @PutMapping("/{id}")
    public ResponseEntity<ClienteResponse> aggiorna(@PathVariable Long id, @RequestBody ClienteRequest request) {
        return clienteService.aggiorna(id, clienteMapper.toDto(request))
                .map(clienteMapper::toResponse)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /** DELETE /api/v1/clienti/{id} → 204 No Content, 404 se non esiste. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> elimina(@PathVariable Long id) {
        return clienteService.elimina(id)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }
}
