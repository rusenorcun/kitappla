package app.kitappla.api.dto;

import jakarta.validation.constraints.NotBlank;

public record PasswordChangeBody(
        @NotBlank(message = "Mevcut şifre zorunludur.") String currentPassword,
        @NotBlank(message = "Yeni şifre zorunludur.") String newPassword,
        @NotBlank(message = "Yeni şifre tekrarı zorunludur.") String confirmPassword
) {}
