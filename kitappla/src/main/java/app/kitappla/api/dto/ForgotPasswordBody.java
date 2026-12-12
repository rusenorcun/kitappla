package app.kitappla.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ForgotPasswordBody(
        @NotBlank(message = "E-posta adresi zorunludur.") @Size(max = 254, message = "E-posta adresi çok uzun.") String email
) {}
