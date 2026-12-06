package com.example.minibank.controller.api;

import com.example.minibank.controller.model.AperturaContoRequest;
import com.example.minibank.controller.model.ContoResponse;
import com.example.minibank.controller.model.MovimentoResponse;
import com.example.minibank.controller.model.VersamentoRequest;
import com.example.minibank.exception.ApiErrorResponse;
import com.example.minibank.validation.IbanValido;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;

/**
 * Contratto delle API dei conti (lezione 09).
 * <p>
 * <b>Paginazione</b>: i parametri {@code page}, {@code size} e {@code sort} della query string diventano
 * un {@link Pageable}. {@code @PageableDefault} fissa i valori se il client non li manda;
 * {@code @ParameterObject} li documenta come tre parametri distinti nella Swagger UI.
 * La risposta {@link PagedModel} ha un formato JSON stabile: {@code {"content": [...], "page": {...}}}.
 */
@Tag(name = "Conti", description = "Conti correnti, versamenti ed estratto conto")
public interface ContoApi {

    @Operation(summary = "Apre un conto per un cliente",
            description = "Il deposito iniziale è facoltativo. L'IBAN è generato da MiniBank.")
    @ApiResponse(responseCode = "201", description = "Conto aperto. L'header Location contiene l'URL del conto.")
    @ApiResponse(responseCode = "404", description = "Cliente non trovato",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @PostMapping("/api/v1/clienti/{clienteId}/conti")
    ResponseEntity<ContoResponse> apri(
            @Parameter(example = "1") @PathVariable @Positive(message = "l'id deve essere un numero positivo") Long clienteId,
            @Valid @RequestBody(required = false) AperturaContoRequest request);

    @Operation(summary = "Conti di un cliente")
    @ApiResponse(responseCode = "200", description = "Conti del cliente (anche nessuno)")
    @ApiResponse(responseCode = "404", description = "Cliente non trovato",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @GetMapping("/api/v1/clienti/{clienteId}/conti")
    List<ContoResponse> contiDelCliente(
            @Parameter(example = "1") @PathVariable @Positive(message = "l'id deve essere un numero positivo") Long clienteId);

    @Operation(summary = "Elenco paginato di tutti i conti",
            description = "Ordinabile per iban o saldo, es. ?sort=saldo,desc")
    @GetMapping("/api/v1/conti")
    PagedModel<ContoResponse> elenco(
            @ParameterObject @PageableDefault(size = 20, sort = "iban") Pageable pageable);

    @Operation(summary = "Dettaglio di un conto")
    @ApiResponse(responseCode = "200", description = "Conto trovato")
    @ApiResponse(responseCode = "400", description = "IBAN non valido",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Conto non trovato",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @GetMapping("/api/v1/conti/{iban}")
    ContoResponse trova(@Parameter(example = "IT60X0542811101000000123456") @PathVariable @IbanValido String iban);

    @Operation(summary = "Versamento su un conto")
    @ApiResponse(responseCode = "201", description = "Versamento registrato")
    @ApiResponse(responseCode = "404", description = "Conto non trovato",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @PostMapping("/api/v1/conti/{iban}/versamenti")
    ResponseEntity<MovimentoResponse> versa(@PathVariable @IbanValido String iban,
                                            @Valid @RequestBody VersamentoRequest request);

    @Operation(summary = "Estratto conto (movimenti a pagine)",
            description = "Di default i più recenti per primi: ?page=0&size=20&sort=dataOra,desc")
    @ApiResponse(responseCode = "200", description = "Una pagina di movimenti")
    @ApiResponse(responseCode = "404", description = "Conto non trovato",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @GetMapping("/api/v1/conti/{iban}/movimenti")
    PagedModel<MovimentoResponse> movimenti(
            @PathVariable @IbanValido String iban,
            @ParameterObject @PageableDefault(size = 20, sort = "dataOra", direction = Sort.Direction.DESC) Pageable pageable);
}
