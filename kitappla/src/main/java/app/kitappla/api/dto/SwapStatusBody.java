package app.kitappla.api.dto;

import jakarta.validation.constraints.NotBlank;

public record SwapStatusBody(
        @NotBlank(message = "Durum belirtilmelidir.") String status
) {}
