package com.example.minibank.controller;

import com.example.minibank.controller.model.ClienteResponse;
import com.example.minibank.controller.model.ContoResponse;
import com.example.minibank.controller.model.ProfiloResponse;
import com.example.minibank.controller.model.RegistrazioneRequest;
import com.example.minibank.exception.ApiErrorResponse;
import com.example.minibank.domain.Ruolo;
import com.example.minibank.security.Autorizzazioni;
import com.example.minibank.service.ClienteService;
import com.example.minibank.service.ContoService;
import com.example.minibank.service.RegistrazioneService;
import com.example.minibank.service.dto.ClienteDto;
import com.example.minibank.service.mapper.ClienteMapper;
import com.example.minibank.service.mapper.ContoMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * L'area personale dell'home banking (lezione 14).
 * <p>
 * Gli endpoint {@code /me} non hanno id nell'URL: il cliente è sempre quello autenticato,
 * quindi non può chiedere dati di altri.
 */
@Tag(name = "Area cliente", description = "Registrazione online e dati dell'utente collegato")
@RestController
@RequiredArgsConstructor
public class AreaClienteController {

    private final RegistrazioneService registrazioneService;
    private final ClienteService clienteService;
    private final ContoService contoService;
    private final ClienteMapper clienteMapper;
    private final ContoMapper contoMapper;

    @Operation(summary = "Registrazione online di un nuovo cliente (pubblico)")
    @SecurityRequirements // nessuna autenticazione richiesta
    @ApiResponse(responseCode = "201", description = "Cliente e credenziali creati")
    @ApiResponse(responseCode = "409", description = "Username, codice fiscale o email già usati",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @PostMapping("/api/v1/registrazione")
    public ResponseEntity<ClienteResponse> registrazione(@Valid @RequestBody RegistrazioneRequest request) {
        ClienteDto cliente = registrazioneService.registra(
                clienteMapper.toDto(request.datiAnagrafici()), request.username(), request.password());
        return ResponseEntity.status(HttpStatus.CREATED).body(clienteMapper.toResponse(cliente));
    }

    /**
     * Lezione 15: {@link Authentication} è il token verificato. {@code getName()} è il claim {@code sub},
     * il cliente arriva dal claim {@code cliente_id} (vedi {@link Autorizzazioni#clienteId}).
     */
    @Operation(summary = "Profilo del cliente collegato")
    @GetMapping("/api/v1/me")
    public ProfiloResponse profilo(Authentication authentication) {
        ClienteResponse cliente = clienteMapper.toResponse(clienteService.trova(Autorizzazioni.clienteId(authentication)));
        return new ProfiloResponse(authentication.getName(), Ruolo.CLIENTE, cliente);
    }

    @Operation(summary = "Conti del cliente collegato")
    @GetMapping("/api/v1/me/conti")
    public List<ContoResponse> mieiConti(Authentication authentication) {
        return contoService.contiDelCliente(Autorizzazioni.clienteId(authentication)).stream()
                .map(contoMapper::toResponse).toList();
    }
}
