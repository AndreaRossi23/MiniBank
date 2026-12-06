package com.example.minibank.controller.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

@Schema(description = "Credenziali di accesso")
public record LoginRequest(
        @Schema(example = "lucia") @NotBlank(message = "lo username è obbligatorio") String username,
        @Schema(example = "Lucia#2026") @NotBlank(message = "la password è obbligatoria") String password
) {

    @Override
    public String toString() {
        return "LoginRequest[username=" + username + "]";
    }
}
