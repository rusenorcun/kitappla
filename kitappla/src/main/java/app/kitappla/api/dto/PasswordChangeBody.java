package app.kitappla.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasswordChangeBody(
        @NotBlank(message = "Mevcut şifre zorunludur.") @Size(max = 128, message = "Şifre çok uzun.") String currentPassword,
        @NotBlank(message = "Yeni şifre zorunludur.") @Size(max = 128, message = "Şifre çok uzun.") String newPassword,
        @NotBlank(message = "Yeni şifre tekrarı zorunludur.") @Size(max = 128, message = "Şifre çok uzun.") String confirmPassword
) {}
