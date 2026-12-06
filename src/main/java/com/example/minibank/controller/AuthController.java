package com.example.minibank.controller;

import com.example.minibank.controller.model.LoginRequest;
import com.example.minibank.controller.model.TokenResponse;
import com.example.minibank.exception.ApiErrorResponse;
import com.example.minibank.security.TokenService;
import com.example.minibank.security.UtenteAutenticato;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Login (lezione 15): username e password in cambio di un token JWT.
 * <p>
 * È l'unico punto in cui passano le credenziali. Da qui in poi il client manda solo il token
 * nell'header {@code Authorization: Bearer ...}, fino alla scadenza.
 */
@Tag(name = "Autenticazione", description = "Login e rilascio del token JWT")
@RestController
@RequiredArgsConstructor
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final TokenService tokenService;

    @Operation(summary = "Login: restituisce un token JWT")
    @SecurityRequirements
    @ApiResponse(responseCode = "200", description = "Credenziali corrette")
    @ApiResponse(responseCode = "401", description = "Credenziali non valide",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @PostMapping("/api/v1/auth/token")
    public ResponseEntity<TokenResponse> token(@Valid @RequestBody LoginRequest request) {
        // Stesso controllo della lezione 14 (UserDetailsService + BCrypt). Se fallisce: AuthenticationException → 401
        Authentication autenticazione = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(request.username(), request.password()));
        TokenService.TokenEmesso token = tokenService.emetti((UtenteAutenticato) autenticazione.getPrincipal());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore()) // un token non deve finire nella cache di un proxy o del browser
                .body(new TokenResponse(token.valore(), "Bearer", token.durataSecondi()));
    }
}
