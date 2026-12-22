package app.kitappla.service;

import app.kitappla.domain.*;
import app.kitappla.repo.ConversationRepository;
import app.kitappla.repo.UserBlockRepository;
import app.kitappla.repo.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Üye engelleme. Etkisi iki yönlüdür: taraflar birbirine mesaj yazamaz, listelerde birbirinin
 * ilanını görmez ve yeni alışveriş başlatamaz (kurallar ilgili servislerdedir). Süren alışveriş
 * kendiliğinden iptal edilmez; engelleyen isterse kendisi iptal eder.
 * <p>
 * Engellenen üye kimliğiyle değil içerik üzerinden (sohbet, ilan, teslimat) belirlenir: üye
 * kimlikleri istemciye açılmaz ve kimlik deneyerek üye adı toplanamaz.
 */
@Service
public class EngelService {

    /** Engelin kimden geldiğini söylemez; engelleyen açığa çıkmamalı. */
    static final String MESAJ_KAPALI = "Bu üyeyle mesajlaşma kapalı.";

    private final UserBlockRepository engeller;
    private final ReportService reports;
    private final ConversationRepository conversations;
    private final UserRepository users;

    public EngelService(UserBlockRepository engeller, ReportService reports,
                        ConversationRepository conversations, UserRepository users) {
        this.engeller = engeller;
        this.reports = reports;
        this.conversations = conversations;
        this.users = users;
    }

    /** İçeriğin sahibini (sohbet ve teslimatta karşı tarafı) engeller. */
    @Transactional
    public UserBlock engelle(User me, ReportKind kind, Long refId) {
        if (kind == null || refId == null || kind == ReportKind.USER)
            throw new IllegalArgumentException("Engellenecek üye belirlenemedi.");
        User hedef = reports.karsiTaraf(me, kind, refId);
        if (hedef.getId().equals(me.getId()))
            throw new IllegalStateException("Kendini engelleyemezsin.");
        boolean yonetimSohbeti = kind == ReportKind.CONVERSATION
                && conversations.findById(refId).map(Conversation::isYonetimSohbeti).orElse(false);
        if (yonetimSohbeti || hedef.isAdmin())
            throw new IllegalStateException("Yönetim engellenemez.");
        if (hedef.isDeleted())
            throw new IllegalStateException("Bu üye hesabını silmiş.");

        // Aynı üyenin eşzamanlı iki isteği tekil anahtara çarpmasın
        users.findByIdForUpdate(me.getId());
        if (engeller.existsByBlockerAndBlocked(me, hedef))
            throw new IllegalStateException("Bu üyeyi zaten engelledin.");
        UserBlock e = new UserBlock();
        e.setBlocker(me);
        e.setBlocked(hedef);
        return engeller.save(e);
    }

    @Transactional
    public void kaldir(User me, Long engelId) {
        engeller.delete(engeller.findByIdAndBlocker(engelId, me)
                .orElseThrow(() -> new IllegalStateException("Engel bulunamadı.")));
    }

    public List<UserBlock> engellediklerim(User me) {
        return engeller.findMine(me);
    }

    /** Sohbetin karşı tarafını ben mi engelledim? Yalnızca kendi engelimi döner. */
    public Optional<UserBlock> engelim(User me, Conversation c) {
        if (c.isYonetimSohbeti()) return Optional.empty();
        return engeller.findByBlockerAndBlocked(me, c.other(me));
    }
}
