package app.kitappla.api.dto;

public record MeetingDto(
        PickupPointDto point,
        String note,
        String at,
        String arrangedAt,
        String remindedAt,
        /** Buluşma iki tarafı da bağlıyor mu; değilse karşı tarafın onayı bekleniyor. */
        boolean confirmed,
        /** Bekleyen öneri ya da değişiklik isteği bu üyenin kararını bekliyor. */
        boolean awaitingMe,
        /** Bekleyen önerinin kimliği; onaylarken/reddederken geri gönderilir. */
        String approvalToken,
        MeetingChangeDto change,
        /** Öneri yanıtsız kaldı; kayıt "no-show" ucuyla cezasız kapatılabilir. */
        boolean unanswered
) {}
