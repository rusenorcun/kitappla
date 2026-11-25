package app.kitappla.api.dto;

import jakarta.validation.constraints.NotBlank;

public record ProfileUpdateBody(
        @NotBlank(message = "Ad boş olamaz.") String name,
        String address,
        String phone,
        String school
) {}
