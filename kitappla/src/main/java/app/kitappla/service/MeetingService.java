package app.kitappla.service;

import app.kitappla.domain.Meeting;
import app.kitappla.domain.PickupPoint;
import app.kitappla.domain.User;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Buluşma bilgisinin doğrulanması ve yazılması. Bağış, istek ve takas
 * akışlarının üçü de aynı kuralları kullansın diye tek yerde toplandı.
 */
@Service
public class MeetingService {

    /** Geçmişe buluşma ayarlanmasın, ama saat farkı/gecikme için küçük bir pay bırak. */
    private static final Duration GECMIS_PAYI = Duration.ofMinutes(15);
    private static final Duration EN_UZAK = Duration.ofDays(60);

    private final PickupPointService points;
    private final NotificationService notifications;

    public MeetingService(PickupPointService points, NotificationService notifications) {
        this.points = points;
        this.notifications = notifications;
    }

    /** {@link #apply} sonucunda ne oldu? */
    public enum Sonuc {
        /** Buluşma yazıldı; karşı taraf onaylayınca bağlayıcı olur. */
        ONERILDI,
        /** Onaylı buluşma yerinde duruyor; değişiklik karşı tarafın kararını bekliyor. */
        DEGISIKLIK_ISTENDI
    }

    /**
     * Girdiyi doğrulayıp uygular. Karşı tarafın onayladığı buluşma tek taraflı değiştirilemez (gelmeyen taraf saati
     * ileri alıp sorumluluktan kaçabilirdi): değişiklik istek olarak bekler, onaylanana kadar eskisi geçerlidir.
     */
    public Sonuc apply(Meeting meeting, MeetingRequest request, User yapan) {
        if (request == null) throw new IllegalStateException("Buluşma bilgisi eksik.");

        PickupPoint point = null;
        if (request.pointId() != null) {
            point = points.findSelectable(request.pointId())
                    .orElseThrow(() -> new IllegalStateException(
                            "Seçtiğin teslim noktası artık kullanılmıyor. Listeden başka bir nokta seç."));
        }

        String note = request.note() == null ? null : request.note().trim();
        if (note != null && note.isEmpty()) note = null;
        if (note != null && note.length() > 300) note = note.substring(0, 300);

        if (point == null && note == null)
            throw new IllegalStateException("Bir teslim noktası seç ya da buluşma yerini yaz.");

        Instant at = request.at();
        if (at == null)
            throw new IllegalStateException("Buluşma zamanını seç.");
        if (at.isBefore(Instant.now().minus(GECMIS_PAYI)))
            throw new IllegalStateException("Buluşma zamanı geçmişte olamaz.");
        if (at.isAfter(Instant.now().plus(EN_UZAK)))
            throw new IllegalStateException("Buluşma en fazla 60 gün sonrasına ayarlanabilir.");

        // Milisaniye: onay kimliği (approvalToken) veritabanından okununca da aynı kalsın
        Instant simdi = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        if (meeting.isConfirmed()) {
            Long eskiNokta = meeting.getPoint() == null ? null : meeting.getPoint().getId();
            Long yeniNokta = point == null ? null : point.getId();
            if (Objects.equals(eskiNokta, yeniNokta) && Objects.equals(meeting.getNote(), note)
                    && at.equals(meeting.getAt()))
                throw new IllegalStateException("Buluşma zaten bu yer ve saate ayarlı.");
            meeting.setChangePoint(point);
            meeting.setChangeNote(note);
            meeting.setChangeAt(at);
            meeting.setChangeBy(yapan.getId());
            meeting.setChangeRequestedAt(simdi);
            return Sonuc.DEGISIKLIK_ISTENDI;
        }
        meeting.setPoint(point);
        meeting.setNote(note);
        meeting.setAt(at);
        meeting.setArrangedAt(simdi);
        meeting.setSetBy(yapan.getId());
        meeting.setConfirmedAt(null);
        meeting.setRemindedAt(null);
        return Sonuc.ONERILDI;
    }

    /** Karşı tarafın önerisini (ilk buluşma ya da değişiklik) onaylar; buluşma iki tarafı da bağlar. */
    public void confirm(Meeting m, User onaylayan, String token) {
        oneriyiDenetle(m, token);
        if (!m.isAwaiting(onaylayan.getId()))
            throw new IllegalStateException("Kendi önerini onaylayamazsın; karşı tarafın yanıtı bekleniyor.");
        boolean degisiklik = m.isChangePending();
        // Geçmiş saat onaylanabilseydi, karşı taraf onaysız sandığı buluşmaya gelmediği için ceza alabilirdi
        if (!Instant.now().isBefore(degisiklik ? m.getChangeAt() : m.getAt()))
            throw new IllegalStateException("Önerilen saat geçti. Yeni bir saat öner.");
        if (degisiklik) {
            m.setPoint(m.getChangePoint());
            m.setNote(m.getChangeNote());
            m.setAt(m.getChangeAt());
            m.setSetBy(m.getChangeBy());
            m.setArrangedAt(Instant.now().truncatedTo(ChronoUnit.MILLIS));
            m.setRemindedAt(null);
            m.clearChange();
        }
        m.setConfirmedAt(Instant.now());
    }

    /**
     * Bekleyen değişiklik isteğini kaldırır: karşı taraf reddeder ya da isteyen vazgeçer. Geçerli buluşma aynen kalır.
     *
     * @return isteyen vazgeçtiyse {@code true}, karşı taraf reddettiyse {@code false}
     */
    public boolean dismissChange(Meeting m, User yapan, String token) {
        if (!m.isChangePending())
            throw new IllegalStateException("Bekleyen bir değişiklik isteği yok.");
        oneriyiDenetle(m, token);
        boolean vazgecti = !m.isAwaiting(yapan.getId());
        m.clearChange();
        return vazgecti;
    }

    private static void oneriyiDenetle(Meeting m, String token) {
        if (m.getApprovalToken() == null)
            throw new IllegalStateException("Onay bekleyen bir buluşma yok.");
        if (!m.getApprovalToken().equals(token))
            throw new IllegalStateException("Öneri bu arada değişti. Güncel hâline bakıp yeniden karar ver.");
    }

    /**
     * "Gelmedi" bildirimi yapılabilir mi?
     *
     * @return karşı taraf buluşmayı onaylamıştı, gelmemesi sayılır ({@code true}); öneriyi hiç yanıtlamadı,
     *         kayıt kimse cezalandırılmadan kapanır ({@code false})
     */
    public boolean checkNoShow(Meeting m, User bildiren) {
        if (!m.isArranged())
            throw new IllegalStateException("Önce bir buluşma ayarlanmış olmalı.");
        if (m.getAt() != null && Instant.now().isBefore(m.getAt()))
            throw new IllegalStateException("Buluşma saati daha gelmedi.");
        if (m.isConfirmed()) return true;
        if (m.isAwaiting(bildiren.getId()))
            throw new IllegalStateException("Bu buluşmayı onaylamadın; gelinmedi bildiremezsin. Yeni bir saat önerebilirsin.");
        if (!m.isUnansweredFor(bildiren.getId()))
            throw new IllegalStateException("Karşı taraf bu buluşmayı onaylamadı. Yanıt vermezse önerinden 24 saat "
                    + "sonra kaydı kapatabilirsin.");
        return false;
    }

    // ---------- Karşı tarafa giden bildirimler ----------

    /** {@code konu}: cümlenin başındaki kayıt adı, ör. {@code "Nutuk" için}. */
    public void notifyApplied(User alan, User yapan, Sonuc sonuc, Meeting m, String konu, String link) {
        if (sonuc == Sonuc.ONERILDI)
            notifications.notify(alan, "meeting_arranged", konu + " buluşma önerildi: " + summary(m)
                    + ". Onayladığında kesinleşir.", link);
        else
            notifications.notify(alan, "meeting_change", yapan.getName() + ", " + konu
                    + " buluşmayı değiştirmek istiyor: " + m.getChangeText()
                    + ". Onaylamazsan " + m.getAtText() + " geçerli kalır.", link, yapan);
    }

    public void notifyConfirmed(User alan, User yapan, Meeting m, String konu, String link) {
        notifications.notify(alan, "meeting_confirmed",
                yapan.getName() + ", " + konu + " buluşmayı onayladı: " + summary(m), link, yapan);
    }

    public void notifyDismissed(User alan, User yapan, boolean vazgecti, Meeting m, String konu, String link) {
        notifications.notify(alan, "meeting_change_closed", yapan.getName() + ", " + konu
                + (vazgecti ? " buluşma değişikliği isteğini geri çekti." : " buluşma değişikliğini kabul etmedi.")
                + " Geçerli buluşma: " + summary(m), link, yapan);
    }

    public void notifyUnanswered(User alan, User yapan, String konu, String link) {
        notifications.notify(alan, "meeting_unanswered", yapan.getName() + ", " + konu
                + " önerdiği buluşmaya yanıt gelmediği için kaydı kapattı.", link, yapan);
    }

    /** Bildirim metinlerinde kullanılan özet. */
    public String summary(Meeting m) {
        String yer = m.getPlaceText();
        String zaman = m.getAtText();
        if (yer == null) return zaman == null ? "" : zaman;
        return zaman == null ? yer : yer + ", " + zaman;
    }
}
