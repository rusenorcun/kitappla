package app.kitappla.api.dto;

public record RequestDto(
        Long id,
        BookDto book,
        String requesterName,
        String requesterInitials,
        String description,
        String source,
        String status,
        String fulfilledByName,
        String fulfilledByInitials,
        MeetingDto meeting,
        Long conversationId,
        String createdAt,
        /** Teşekkür notu gönderildi mi (bir kez gönderilir). */
        boolean thanked,
        /** İstek bu üyenin mi: kendi isteği açık listede karşılanabilir görünmesin. */
        boolean mine
) {}
