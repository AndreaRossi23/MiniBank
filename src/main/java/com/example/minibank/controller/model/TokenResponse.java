package com.example.minibank.controller.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Formato standard di OAuth2 (RFC 6749): i nomi dei campi sono in snake_case,
 * per questo {@code @JsonProperty} (i client OAuth si aspettano esattamente questi nomi).
 */
@Schema(description = "Token di accesso")
public record TokenResponse(
        @JsonProperty("access_token") String accessToken,
        @JsonProperty("token_type") @Schema(example = "Bearer") String tokenType,
        @JsonProperty("expires_in") @Schema(description = "Validità in secondi", example = "900") long expiresIn
) {
}
