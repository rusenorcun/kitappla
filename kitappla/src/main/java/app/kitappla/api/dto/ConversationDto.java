package app.kitappla.api.dto;

public record ConversationDto(
        Long id,
        String kind,
        Long refId,
        String title,
        String counterpartName,
        String counterpartInitials,
        String lastMessage,
        String lastAt,
        long unread,
        /* Salt okunur: alışveriş kapandı ya da karşı taraf hesabını sildi */
        boolean archived,
        /* Karşı tarafı ben engellediysem engelin kimliği (kaldırmak için), yoksa null */
        Long blockId
) {}
