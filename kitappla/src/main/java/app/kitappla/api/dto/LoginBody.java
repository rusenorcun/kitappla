package app.kitappla.api.dto;

import jakarta.validation.constraints.NotBlank;

public record LoginBody(
        @NotBlank(message = "E-posta adresi zorunludur.") String email,
        @NotBlank(message = "Şifre zorunludur.") String password
) {}
