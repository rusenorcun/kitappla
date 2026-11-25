package app.kitappla.api.dto;

import jakarta.validation.constraints.NotBlank;

public record PreviewBody(
        @NotBlank(message = "Bağlantı zorunludur.") String purchaseLink
) {}
