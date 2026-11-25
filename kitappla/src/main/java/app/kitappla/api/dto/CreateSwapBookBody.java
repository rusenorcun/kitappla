package app.kitappla.api.dto;

import jakarta.validation.constraints.NotBlank;

public record CreateSwapBookBody(
        @NotBlank(message = "Kitap adı zorunludur.") String title,
        String author,
        String note,
        String purchaseLink,
        String coverUrl
) {}
