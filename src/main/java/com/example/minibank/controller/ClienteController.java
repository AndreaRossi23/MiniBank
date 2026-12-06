package com.example.minibank.controller;

import com.example.minibank.controller.model.ClienteRequest;
import com.example.minibank.controller.model.ClienteResponse;
import com.example.minibank.service.ClienteService;
import com.example.minibank.service.dto.ClienteDto;
import com.example.minibank.service.mapper.ClienteMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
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
 * API dell'anagrafica clienti.
 * <p>
 * <b>Lezione 04:</b> confronta con la lezione 03, il controller è più semplice. Niente più
 * {@code Optional.map(...).orElse(notFound())}: il "percorso felice" è l'unico scritto qui,
 * gli errori li gestisce {@code GlobalExceptionHandler}.
 * <ul>
 *   <li>{@code @Valid}: valida il body con le annotazioni di {@link ClienteRequest} → 400 se non va.</li>
 *   <li>{@code @Positive}: valida un parametro del metodo (l'id deve essere maggiore di zero) → 400.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/clienti")
@RequiredArgsConstructor
public class ClienteController {

    private final ClienteService clienteService;
    private final ClienteMapper clienteMapper;

    /** POST /api/v1/clienti → 201 Created; 400 dati non validi; 409 duplicato; 422 minorenne. */
    @PostMapping
    public ResponseEntity<ClienteResponse> registra(@Valid @RequestBody ClienteRequest request) {
        ClienteDto cliente = clienteService.registra(clienteMapper.toDto(request));
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(cliente.id())
                .toUri();
        return ResponseEntity.created(location).body(clienteMapper.toResponse(cliente));
    }

    /** GET /api/v1/clienti → 200 OK con la lista (anche vuota). */
    @GetMapping
    public List<ClienteResponse> elenco() {
        return clienteService.elenco().stream().map(clienteMapper::toResponse).toList();
    }

    /** GET /api/v1/clienti/{id} → 200 OK; 404 se non esiste; 400 se l'id non è un numero positivo. */
    @GetMapping("/{id}")
    public ClienteResponse trova(@PathVariable @Positive(message = "l'id deve essere un numero positivo") Long id) {
        return clienteMapper.toResponse(clienteService.trova(id));
    }

    /** GET /api/v1/clienti/search?cognome=ross oppure ?citta=Milano (parametri facoltativi). */
    @GetMapping("/search")
    public List<ClienteResponse> cerca(@RequestParam(required = false) String cognome,
                                       @RequestParam(required = false) String citta) {
        return clienteService.cerca(cognome, citta).stream().map(clienteMapper::toResponse).toList();
    }

    /** PUT /api/v1/clienti/{id} → 200 OK; 404; 400; 409; 422. */
    @PutMapping("/{id}")
    public ClienteResponse aggiorna(@PathVariable @Positive(message = "l'id deve essere un numero positivo") Long id,
                                    @Valid @RequestBody ClienteRequest request) {
        return clienteMapper.toResponse(clienteService.aggiorna(id, clienteMapper.toDto(request)));
    }

    /** DELETE /api/v1/clienti/{id} → 204 No Content; 404 se non esiste. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> elimina(@PathVariable @Positive(message = "l'id deve essere un numero positivo") Long id) {
        clienteService.elimina(id);
        return ResponseEntity.noContent().build();
    }
}
