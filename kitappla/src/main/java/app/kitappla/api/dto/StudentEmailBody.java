package app.kitappla.api.dto;

import jakarta.validation.constraints.NotBlank;

public record StudentEmailBody(
        @NotBlank(message = "Okul e-posta adresi zorunludur.") String email,
        String level,
        String school
) {}
