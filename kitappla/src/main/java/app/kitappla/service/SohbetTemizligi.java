package app.kitappla.service;

import app.kitappla.domain.*;
import app.kitappla.repo.ConversationRepository;
import app.kitappla.repo.MessageRepository;
import app.kitappla.repo.ReportRepository;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Hesabını silen üyenin yazışmalarını kaldırır.
 * <p>
 * Eşleşme sohbetinde yalnızca silinen üyenin mesajları yer tutucuyla değiştirilir; karşı tarafın kendi
 * yazdıkları kalır. Yönetimle yazışma tamamen silinir. Açık şikâyeti olan sohbet inceleme bitene kadar
 * olduğu gibi bekler, şikâyet sonuçlanınca {@link #sikayetSonuclandi} temizler.
 */
@Component
class SohbetTemizligi {

    static final String YER_TUTUCU = "Bu mesaj, gönderen hesabını sildiği için kaldırıldı.";

    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final ReportRepository reports;

    SohbetTemizligi(ConversationRepository conversations, MessageRepository messages, ReportRepository reports) {
        this.conversations = conversations;
        this.messages = messages;
        this.reports = reports;
    }

    /** Silinen üyenin taraf olduğu bir sohbeti arşivler ve (bekleyen inceleme yoksa) temizler. */
    void uyeAyrildi(Conversation c, User silinen) {
        if (c.isYonetimSohbeti()) {
            // Eski bir yöneticinin başka üyelere yazdığı yanıtlar o üyelerin kaydıdır; kalır.
            if (!c.getUserA().getId().equals(silinen.getId())) return;
            boolean inceleniyor = c.getKind() == ConversationKind.REPORT
                    && reports.findById(c.getRefId()).map(r -> r.getStatus() == ReportStatus.OPEN).orElse(false);
            if (!inceleniyor) sil(c);
            return;
        }
        if (!c.isArchived()) c.archive();
        conversations.save(c);
        if (!acikSikayetVar(c)) mesajlariKaldir(c, silinen);
    }

    /** Şikâyet sonuçlandı: hesabı bu arada silinmiş tarafların bekletilen içeriği artık kaldırılır. */
    void sikayetSonuclandi(Report r) {
        if (r.getKind() == ReportKind.CONVERSATION) {
            conversations.findByIdWithUsers(r.getRefId())
                    .filter(c -> !c.isYonetimSohbeti() && !acikSikayetVar(c))
                    .ifPresent(c -> {
                        if (c.getUserA().isDeleted()) mesajlariKaldir(c, c.getUserA());
                        if (c.getUserB().isDeleted()) mesajlariKaldir(c, c.getUserB());
                    });
        }
        if (r.getReporter().isDeleted()) {
            r.setNote(null);
            conversations.findByKindAndRefId(ConversationKind.REPORT, r.getId()).ifPresent(this::sil);
        }
    }

    private boolean acikSikayetVar(Conversation c) {
        return reports.existsByKindAndRefIdAndStatus(ReportKind.CONVERSATION, c.getId(), ReportStatus.OPEN);
    }

    private void sil(Conversation c) {
        messages.deleteByConversation(c);
        conversations.delete(c);
    }

    private void mesajlariKaldir(Conversation c, User silinen) {
        List<Message> hepsi = messages.findByConversation(c);
        for (Message m : hepsi) {
            if (m.getSender().getId().equals(silinen.getId())) m.setBody(YER_TUTUCU);
        }
        messages.saveAll(hepsi);
        if (!hepsi.isEmpty() && hepsi.getLast().getSender().getId().equals(silinen.getId())) {
            c.setLastMessage(YER_TUTUCU);
            conversations.save(c);
        }
    }
}
