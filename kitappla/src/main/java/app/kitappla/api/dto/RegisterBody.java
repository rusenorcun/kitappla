package app.kitappla.api.dto;

import jakarta.validation.constraints.NotBlank;

public record RegisterBody(
        @NotBlank(message = "Ad zorunludur.") String name,
        @NotBlank(message = "E-posta adresi zorunludur.") String email,
        @NotBlank(message = "Şifre zorunludur.") String password,
        String school,
        String level,
        String phone,
        String address
) {}
