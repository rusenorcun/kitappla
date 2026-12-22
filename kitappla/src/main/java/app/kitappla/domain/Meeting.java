package app.kitappla.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Kampüs içi yüz yüze buluşma bilgisi. Bağış talebi, karşılanan istek ve
 * kabul edilen takas kayıtlarına gömülür.
 * <p>
 * Nokta ya yönetimin tanımladığı listeden seçilir ({@code point}) ya da listede
 * yoksa serbest metin olarak yazılır ({@code note}). İkisi birden dolu olabilir:
 * seçilen noktaya ek açıklama ("kütüphane girişinde, saat 14'te kırmızı çanta").
 */
@Embeddable
@Getter
@Setter
public class Meeting {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "meeting_point_id")
    private PickupPoint point;

    /** Listede olmayan yer ya da ek tarif. */
    @Column(name = "meeting_note", length = 300)
    private String note;

    /** Kararlaştırılan buluşma zamanı. */
    @Column(name = "meeting_at")
    private Instant at;

    /** Buluşmanın kaydedildiği an; boşsa henüz ayarlanmamış demektir. */
    @Column(name = "meeting_arranged_at")
    private Instant arrangedAt;

    /** Hatırlatma gönderildiği an; aynı buluşma için iki kez hatırlatılmaz. */
    @Column(name = "meeting_reminded_at")
    private Instant remindedAt;

    /** Geçerli buluşmayı belirleyen (öneren) üye; bu alan eklenmeden önceki kayıtlarda boştur. */
    @Column(name = "meeting_set_by")
    private Long setBy;

    /** Karşı tarafın buluşmayı onayladığı an. */
    @Column(name = "meeting_confirmed_at")
    private Instant confirmedAt;

    // ---------- Onaylı buluşma için bekleyen değişiklik isteği ----------

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "meeting_change_point_id")
    private PickupPoint changePoint;

    @Column(name = "meeting_change_note", length = 300)
    private String changeNote;

    @Column(name = "meeting_change_at")
    private Instant changeAt;

    @Column(name = "meeting_change_by")
    private Long changeBy;

    @Column(name = "meeting_change_requested_at")
    private Instant changeRequestedAt;

    @Transient
    public boolean isArranged() {
        return arrangedAt != null;
    }

    /**
     * Buluşma iki tarafı da bağlıyor mu? Onay zorunluluğundan önce ayarlanmış kayıtlarda öneren
     * bilinmez; o günün kuralıyla geçerli sayılırlar.
     */
    @Transient
    public boolean isConfirmed() {
        return isArranged() && (confirmedAt != null || setBy == null);
    }

    @Transient
    public boolean isChangePending() {
        return changeRequestedAt != null;
    }

    /** Yanıt bekleyen öneri (ilk buluşma ya da değişiklik isteği) bu üyenin kararını mı bekliyor? */
    @Transient
    public boolean isAwaiting(Long userId) {
        if (isChangePending()) return !changeBy.equals(userId);
        return isArranged() && !isConfirmed() && !setBy.equals(userId);
    }

    /**
     * Yanıt bekleyen önerinin kimliği; yoksa {@code null}. Onaylayan bunu geri gönderir: ekranda gördüğünden
     * sonra değiştirilmiş bir öneriyi farkında olmadan onaylayamaz.
     */
    @Transient
    public String getApprovalToken() {
        Instant an = isChangePending() ? changeRequestedAt : isArranged() && !isConfirmed() ? arrangedAt : null;
        return an == null ? null : String.valueOf(an.toEpochMilli());
    }

    /** Buluşma onaylandı ve saati geçti; "gelmedi" yalnızca bundan sonra bildirilebilir. */
    @Transient
    public boolean isMissable() {
        return isConfirmed() && at != null && !isUpcoming();
    }

    /** Karşı tarafa yanıt vermesi için tanınan süre; dolunca öneren kaydı cezasız kapatabilir. */
    private static final Duration YANIT_SURESI = Duration.ofHours(24);

    /** Karşı taraf öneriyi hiç yanıtlamadı: saat geçti ve yanıt süresi doldu. */
    @Transient
    public boolean isUnansweredFor(Long userId) {
        return isArranged() && !isConfirmed() && setBy.equals(userId) && !isUpcoming()
                && Instant.now().isAfter(arrangedAt.plus(YANIT_SURESI));
    }

    private boolean isUpcoming() {
        return at != null && Instant.now().isBefore(at);
    }

    public void clearChange() {
        changePoint = null;
        changeNote = null;
        changeAt = null;
        changeBy = null;
        changeRequestedAt = null;
    }

    /** Şablonlarda gösterim: seçilen nokta ve/veya serbest metin. */
    @Transient
    public String getPlaceText() {
        return yer(point, note);
    }

    /** İstenen değişikliğin yeri ve zamanı, gösterim için. */
    @Transient
    public String getChangeText() {
        if (!isChangePending()) return null;
        return yer(changePoint, changeNote) + ", " + zaman(changeAt);
    }

    private static String yer(PickupPoint point, String note) {
        if (point != null && note != null && !note.isBlank()) return point.getFullName() + " · " + note;
        if (point != null) return point.getFullName();
        return note;
    }

    /** Şablonlarda gösterim için yerel saat (Thymeleaf Instant'ı biçimleyemiyor). */
    @Transient
    public String getAtText() {
        return zaman(at);
    }

    private static String zaman(Instant at) {
        if (at == null) return null;
        return DateTimeFormatter.ofPattern("d MMMM EEEE, HH:mm", new java.util.Locale("tr"))
                .withZone(ZoneId.systemDefault()).format(at);
    }

    /** HTML5 datetime-local input alanı için uygun format (yyyy-MM-ddTHH:mm). */
    @Transient
    public String getAtInputFormat() {
        if (at == null) return null;
        return DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
                .withZone(ZoneId.systemDefault()).format(at);
    }
}
