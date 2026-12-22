package app.kitappla.service;

import app.kitappla.domain.*;
import app.kitappla.mail.MailService;
import app.kitappla.repo.*;
import app.kitappla.security.UserSessionService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

/**
 * Hesap silme; üyenin kendisi (web, mobil) ve yönetim aynı kuralı kullanır.
 * <p>
 * Hiç kaydı olmayan üyenin satırı tamamen silinir. Bağış, istek, takas ya da eşleşme sohbeti olan
 * üyenin satırı ise anonimleştirilir: kişisel bilgileri kaldırılır, karşı tarafların geçmişi
 * "Silinmiş üye" adıyla kalır. Süren süreçler askıya almadaki gibi iptal edilir ve karşı tarafın
 * hakkı iade edilir.
 */
@Service
public class HesapSilmeService {

    private final UserRepository users;
    private final DonationRepository donations;
    private final ClaimRepository claims;
    private final BookRequestRepository requests;
    private final SwapBookRepository swapBooks;
    private final SwapOfferRepository swapOffers;
    private final NotificationRepository notifications;
    private final NotificationService bildirimler;
    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final ReportRepository reports;
    private final AuthTokenRepository authTokens;
    private final UserBlockRepository engeller;
    private final DonationService donationService;
    private final RequestService requestService;
    private final SwapService swapService;
    private final DocumentService documents;
    private final SohbetTemizligi sohbetTemizligi;
    private final UserSessionService userSessions;
    private final PasswordEncoder encoder;
    private final MailService mail;
    private final CacheManager cacheManager;

    @PersistenceContext
    private EntityManager em;

    public HesapSilmeService(UserRepository users, DonationRepository donations, ClaimRepository claims,
                             BookRequestRepository requests, SwapBookRepository swapBooks,
                             SwapOfferRepository swapOffers, NotificationRepository notifications,
                             NotificationService bildirimler,
                             ConversationRepository conversations, MessageRepository messages,
                             ReportRepository reports, AuthTokenRepository authTokens,
                             UserBlockRepository engeller, DonationService donationService,
                             RequestService requestService, SwapService swapService,
                             DocumentService documents, SohbetTemizligi sohbetTemizligi,
                             UserSessionService userSessions, PasswordEncoder encoder,
                             MailService mail, CacheManager cacheManager) {
        this.users = users;
        this.donations = donations;
        this.claims = claims;
        this.requests = requests;
        this.swapBooks = swapBooks;
        this.swapOffers = swapOffers;
        this.notifications = notifications;
        this.bildirimler = bildirimler;
        this.conversations = conversations;
        this.messages = messages;
        this.reports = reports;
        this.authTokens = authTokens;
        this.engeller = engeller;
        this.donationService = donationService;
        this.requestService = requestService;
        this.swapService = swapService;
        this.documents = documents;
        this.sohbetTemizligi = sohbetTemizligi;
        this.userSessions = userSessions;
        this.encoder = encoder;
        this.mail = mail;
        this.cacheManager = cacheManager;
    }

    /** Üyenin kendi hesabını silmesi; açık bırakılmış bir oturumla silinmesin diye şifre istenir. */
    @Transactional
    public void kendiHesabiniSil(User me, String password) {
        User u = users.findByIdForUpdate(me.getId())
                .orElseThrow(() -> new IllegalStateException("Kullanıcı bulunamadı."));
        if (u.isAdmin())
            throw new IllegalStateException("Yönetici hesabı buradan silinemez; önce yönetici yetkisi kaldırılmalı.");
        if (password == null || !encoder.matches(password, u.getPasswordHash()))
            throw new IllegalStateException("Şifren hatalı.");
        sil(u, true);
    }

    /** @param u kilitlenerek okunmuş, silinmesine karar verilmiş üye */
    @Transactional
    public void sil(User u, boolean kendisi) {
        if (u.isDeleted()) throw new IllegalStateException("Bu hesap zaten silinmiş.");
        mail.send(u.getEmail(), "Hesabın silindi", "hesap-silindi", Map.of("ad", u.getName(), "kendisi", kendisi));
        // Kalıcı oturumlar e-postayla bulunur: adres değişmeden kapatılmalı
        userSessions.expireUserSessions(u.getId());
        String belge = u.getDocumentPath();
        NotificationService.commitSonrasi(() -> documents.discard(belge));

        engeller.deleteByUye(u);
        authTokens.deleteByUser(u);
        notifications.deleteByUser(u);
        bildirimler.uyeSilindi(u);
        if (kaydiVar(u)) anonimlestir(u);
        else tamamenSil(u);
        rozetleriTazele();
    }

    /** Satırı korumayı gerektiren bir kayıt var mı (karşı tarafın geçmişi ya da süren bir inceleme). */
    private boolean kaydiVar(User u) {
        return donations.countByDonor(u) > 0
                || claims.countByStudent(u) > 0
                || requests.countByStudent(u) > 0
                || requests.countByFulfilledBy(u) > 0
                || swapBooks.countByUser(u) > 0
                || swapOffers.countByFromUserOrToUser(u, u) > 0
                || conversations.findByUserAOrUserB(u, u).stream().anyMatch(c -> !c.isYonetimSohbeti())
                || reports.existsByReportedUserAndStatus(u, ReportStatus.OPEN);
    }

    private void tamamenSil(User u) {
        conversations.findByUserAOrUserB(u, u).forEach(c -> {
            messages.deleteByConversation(c);
            conversations.delete(c);
        });
        reports.nullifyReportedUser(u);
        reports.nullifyReviewedBy(u);
        reports.deleteByReporter(u);
        users.delete(u);
    }

    private void anonimlestir(User u) {
        u.setDeletedAt(Instant.now());   // iptal bildirimleri "hesabını sildiği için" desin
        donationService.askiyaAlinanUyeninTalepleriniIptalEt(u);
        requestService.askiyaAlinanUyeninIstekleriniKapat(u);
        swapService.askiyaAlinanUyeninTakaslariniIptalEt(u);
        em.flush();

        ilanlariKapat(u);
        conversations.findByUserAOrUserB(u, u).forEach(c -> sohbetTemizligi.uyeAyrildi(c, u));
        calistir("update Report r set r.note = null where r.reporter.id = :id and r.status <> app.kitappla.domain.ReportStatus.OPEN", u);

        u.setName(User.SILINMIS_AD);
        u.setEmail("silinmis-" + u.getId() + "@silinmis.invalid");
        u.setPasswordHash(encoder.encode(UUID.randomUUID().toString()));
        u.setPhone(null);
        u.setAddress(null);
        u.setSchool(null);
        u.setSchoolLevel(null);
        u.setStudentStatus(StudentStatus.NONE);
        u.setStudentEmail(null);
        u.setDocumentNo(null);
        u.setDocumentPath(null);
        u.setNoShowCount(0);
        u.setBlocked(true);
        users.save(u);
    }

    /** Açık ilanları kapatır, üyenin yazdığı serbest metinleri siler. */
    private void ilanlariKapat(User u) {
        calistir("update Donation d set d.status = app.kitappla.domain.DonationStatus.CLOSED, d.description = null, "
                + "d.preferredPointNote = null where d.donor.id = :id", u);
        calistir("update SwapBook s set s.status = app.kitappla.domain.SwapBookStatus.CLOSED, s.note = null "
                + "where s.user.id = :id", u);
        calistir("update BookRequest r set r.status = app.kitappla.domain.RequestStatus.CANCELLED "
                + "where r.student.id = :id and r.status = app.kitappla.domain.RequestStatus.OPEN", u);
        calistir("update BookRequest r set r.description = null where r.student.id = :id", u);
        calistir("update SwapOffer o set o.message = null where o.fromUser.id = :id", u);
        for (String varlik : List.of("Claim", "BookRequest", "SwapOffer")) {
            calistir("update " + varlik + " k set k.meeting.note = null where k.meeting.setBy = :id", u);
            calistir("update " + varlik + " k set k.meeting.changeNote = null where k.meeting.changeBy = :id", u);
        }
    }

    private void calistir(String jpql, User u) {
        em.createQuery(jpql).setParameter("id", u.getId()).executeUpdate();
    }

    private void rozetleriTazele() {
        for (String isim : cacheManager.getCacheNames()) {
            Cache c = cacheManager.getCache(isim);
            if (c != null) c.clear();
        }
    }
}
