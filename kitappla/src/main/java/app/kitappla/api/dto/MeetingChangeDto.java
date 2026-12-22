package app.kitappla.api.dto;

/** Onaylı buluşma için bekleyen değişiklik isteği. */
public record MeetingChangeDto(
        PickupPointDto point,
        String note,
        String at,
        /** İsteği bu yanıtı alan üye mi gönderdi? */
        boolean mine
) {}
