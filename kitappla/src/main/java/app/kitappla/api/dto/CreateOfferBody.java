package app.kitappla.api.dto;

import jakarta.validation.constraints.NotNull;

public record CreateOfferBody(
        @NotNull(message = "Teklif verilecek kitap seçilmelidir.") Long targetBookId,
        @NotNull(message = "Teklif edeceğin kitabı seçmelisin.") Long offeredBookId,
        String message
) {}
