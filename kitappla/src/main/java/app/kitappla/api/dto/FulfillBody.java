package app.kitappla.api.dto;

/** {@code source} boşsa sunucu, web formundaki gibi özelliğe göre varsayılanı seçer. */
public record FulfillBody(
        String source
) {}
