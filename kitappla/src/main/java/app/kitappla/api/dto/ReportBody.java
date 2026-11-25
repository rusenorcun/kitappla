package app.kitappla.api.dto;

import jakarta.validation.constraints.NotBlank;

public record ReportBody(
        @NotBlank(message = "Şikâyet nedeni seçilmelidir.") String reason,
        String note
) {}
