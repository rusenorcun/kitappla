package app.kitappla.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginBody(
        @NotBlank(message = "E-posta adresi zorunludur.") @Size(max = 254, message = "E-posta adresi çok uzun.") String email,
        @NotBlank(message = "Şifre zorunludur.") @Size(max = 128, message = "Şifre çok uzun.") String password
) {}
