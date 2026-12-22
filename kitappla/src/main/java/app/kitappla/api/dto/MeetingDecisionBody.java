package app.kitappla.api.dto;

import jakarta.validation.constraints.NotBlank;

/** Buluşma onayı/reddi: karar verilen önerinin {@link MeetingDto#approvalToken()} değeri. */
public record MeetingDecisionBody(@NotBlank(message = "Karar verilen öneri belirtilmeli.") String token) {}
