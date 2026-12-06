package com.example.minibank.controller;

import com.example.minibank.controller.model.ClienteRequest;
import com.example.minibank.controller.model.ClienteResponse;
import com.example.minibank.service.ClienteService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

/**
 * API dell'anagrafica clienti.
 * <p>
 * {@code @RestController} = {@code @Controller} + {@code @ResponseBody}: ogni metodo restituisce
 * dati (convertiti in JSON da Jackson), non pagine HTML. {@code @RequestMapping} fissa il prefisso
 * comune; la versione nel path ({@code /v1}) permette in futuro una {@code /v2} senza rompere i client.
 */
@RestController
@RequestMapping("/api/v1/clienti")
@RequiredArgsConstructor
public class ClienteController {

    private final ClienteService clienteService;

    /** POST /api/v1/clienti → 201 Created + header Location con l'URL del nuovo cliente. */
    @PostMapping
    public ResponseEntity<ClienteResponse> registra(@RequestBody ClienteRequest request) {
        ClienteResponse cliente = clienteService.registra(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(cliente.id())
                .toUri();
        return ResponseEntity.created(location).body(cliente);
    }

    /** GET /api/v1/clienti → 200 OK con la lista (anche vuota). */
    @GetMapping
    public ResponseEntity<List<ClienteResponse>> elenco() {
        return ResponseEntity.ok(clienteService.elenco());
    }

    /** GET /api/v1/clienti/{id} → 200 OK se esiste, 404 Not Found altrimenti. */
    @GetMapping("/{id}")
    public ResponseEntity<ClienteResponse> trova(@PathVariable Long id) {
        return clienteService.trova(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /** Esercizio: GET /api/v1/clienti/search?cognome=ros → filtro con query parameter. */
    @GetMapping("/search")
    public ResponseEntity<List<ClienteResponse>> cercaPerCognome(@RequestParam String cognome) {
        return ResponseEntity.ok(clienteService.cercaPerCognome(cognome));
    }
}
