package app.kitappla.api.dto;

import jakarta.validation.constraints.NotBlank;

public record ForgotPasswordBody(
        @NotBlank(message = "E-posta adresi zorunludur.") String email
) {}
