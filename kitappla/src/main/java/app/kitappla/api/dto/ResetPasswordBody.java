package app.kitappla.api.dto;

import jakarta.validation.constraints.NotBlank;

public record ResetPasswordBody(
        @NotBlank(message = "Sıfırlama bağlantısı geçersiz.") String token,
        @NotBlank(message = "Yeni şifre zorunludur.") String newPassword,
        @NotBlank(message = "Yeni şifre tekrarı zorunludur.") String confirmPassword
) {}
