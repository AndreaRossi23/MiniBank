package com.example.minibank.controller.api;

import com.example.minibank.controller.model.ClienteRequest;
import com.example.minibank.controller.model.ClienteResponse;
import com.example.minibank.exception.ApiErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * Il <b>contratto</b> delle API clienti: path, parametri, validazione e documentazione OpenAPI.
 * <p>
 * Tenere tutto questo in un'interfaccia lascia il {@code ClienteController} corto e leggibile
 * (contiene solo il codice che fa il lavoro). È anche la stessa struttura che si ottiene con
 * l'approccio <i>contract-first</i>: si scrive il file YAML OpenAPI e il plugin
 * {@code openapi-generator} genera un'interfaccia come questa, da implementare.
 * <p>
 * Le annotazioni {@code io.swagger.v3.oas.annotations.*} non cambiano il comportamento:
 * arricchiscono solo la specifica pubblicata su {@code /v3/api-docs} e la Swagger UI.
 */
@Tag(name = "Clienti", description = "Anagrafica dei clienti di MiniBank")
@RequestMapping("/api/v1/clienti")
public interface ClienteApi {

    String ESEMPIO_404 = """
            {
              "timestamp": "2026-12-06T11:23:18Z",
              "status": 404,
              "error": "Not Found",
              "code": "CLIENTE_NON_TROVATO",
              "message": "Cliente con id 42 non trovato",
              "path": "/api/v1/clienti/42"
            }""";

    String ESEMPIO_400 = """
            {
              "timestamp": "2026-12-06T11:23:18Z",
              "status": 400,
              "error": "Bad Request",
              "code": "RICHIESTA_NON_VALIDA",
              "message": "La richiesta contiene dati non validi",
              "path": "/api/v1/clienti",
              "dettagli": [ { "campo": "email", "messaggio": "l'email non è valida" } ]
            }""";

    String ESEMPIO_409 = """
            {
              "timestamp": "2026-12-06T11:23:18Z",
              "status": 409,
              "error": "Conflict",
              "code": "CODICE_FISCALE_GIA_REGISTRATO",
              "message": "Esiste già un cliente con codice fiscale RSSMRA90E14F205X",
              "path": "/api/v1/clienti"
            }""";

    String ESEMPIO_422 = """
            {
              "timestamp": "2026-12-06T11:23:18Z",
              "status": 422,
              "error": "Unprocessable Content",
              "code": "CLIENTE_MINORENNE",
              "message": "MiniBank accetta solo clienti maggiorenni",
              "path": "/api/v1/clienti"
            }""";

    @Operation(summary = "Registra un nuovo cliente",
            description = "Il cliente deve essere maggiorenne; codice fiscale ed email devono essere unici.")
    @ApiResponse(responseCode = "201", description = "Cliente registrato. L'header Location contiene l'URL del cliente.")
    @ApiResponse(responseCode = "400", description = "Dati non validi",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class),
                    examples = @ExampleObject(value = ESEMPIO_400)))
    @ApiResponse(responseCode = "409", description = "Codice fiscale o email già registrati",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class),
                    examples = @ExampleObject(value = ESEMPIO_409)))
    @ApiResponse(responseCode = "422", description = "Il cliente è minorenne",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class),
                    examples = @ExampleObject(value = ESEMPIO_422)))
    @PostMapping
    ResponseEntity<ClienteResponse> registra(@Valid @RequestBody ClienteRequest request);

    @Operation(summary = "Elenco di tutti i clienti")
    @ApiResponse(responseCode = "200", description = "Lista dei clienti (anche vuota)")
    @GetMapping
    List<ClienteResponse> elenco();

    @Operation(summary = "Dettaglio di un cliente")
    @ApiResponse(responseCode = "200", description = "Cliente trovato")
    @ApiResponse(responseCode = "400", description = "Id non valido (non numerico o non positivo)",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Cliente non trovato",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class),
                    examples = @ExampleObject(value = ESEMPIO_404)))
    @GetMapping("/{id}")
    ClienteResponse trova(
            @Parameter(description = "Id del cliente", example = "1")
            @PathVariable @Positive(message = "l'id deve essere un numero positivo") Long id);

    @Operation(summary = "Ricerca clienti",
            description = "Per cognome (anche parziale, senza distinguere maiuscole) oppure per città. "
                    + "Se è indicata la città, il cognome viene ignorato.")
    @ApiResponse(responseCode = "200", description = "Clienti trovati (anche nessuno)")
    @GetMapping("/search")
    List<ClienteResponse> cerca(
            @Parameter(description = "Parte del cognome", example = "ross")
            @RequestParam(required = false) String cognome,
            @Parameter(description = "Città di residenza", example = "Milano")
            @RequestParam(required = false) String citta);

    @Operation(summary = "Aggiorna i dati di un cliente")
    @ApiResponse(responseCode = "200", description = "Cliente aggiornato")
    @ApiResponse(responseCode = "400", description = "Dati non validi",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Cliente non trovato",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Codice fiscale o email già usati da un altro cliente",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "422", description = "Il cliente risulterebbe minorenne",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @PutMapping("/{id}")
    ClienteResponse aggiorna(
            @Parameter(description = "Id del cliente", example = "1")
            @PathVariable @Positive(message = "l'id deve essere un numero positivo") Long id,
            @Valid @RequestBody ClienteRequest request);

    @Operation(summary = "Elimina un cliente")
    @ApiResponse(responseCode = "204", description = "Cliente eliminato")
    @ApiResponse(responseCode = "404", description = "Cliente non trovato",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @DeleteMapping("/{id}")
    ResponseEntity<Void> elimina(
            @Parameter(description = "Id del cliente", example = "1")
            @PathVariable @Positive(message = "l'id deve essere un numero positivo") Long id);
}
