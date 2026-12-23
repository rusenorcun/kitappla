package app.kitappla.service;

import app.kitappla.domain.*;
import app.kitappla.repo.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Yönetim işlemleri: öğrenci belgesi onayı, üye yönetimi ve içerik moderasyonu.
 * Her işlem ilgili üyeye bildirim bırakır; sessiz müdahale yapılmaz.
 */
@Service
public class AdminService {

    private final UserRepository users;
    private final BookRepository books;
    private final DonationRepository donations;
    private final ClaimRepository claims;
    private final BookRequestRepository requests;
    private final SwapBookRepository swapBooks;
    private final SwapOfferRepository swapOffers;
    private final ConversationRepository conversations;
    private final NotificationService notifications;
    private final AuthTokenRepository authTokens;
    private final app.kitappla.security.UserSessionService userSessions;
    private final Path documentDir;
    private final DonationService donationService;
    private final RequestService requestService;
    private final SwapService swapService;
    private final DocumentService documents;
    private final HesapSilmeService hesapSilme;
    private final app.kitappla.mail.MailService mail;

    public AdminService(UserRepository users, BookRepository books, DonationRepository donations,
                        ClaimRepository claims, BookRequestRepository requests, SwapBookRepository swapBooks,
                        SwapOfferRepository swapOffers,
                        ConversationRepository conversations,
                        NotificationService notifications,
                        AuthTokenRepository authTokens,
                        app.kitappla.security.UserSessionService userSessions,
                        @Value("${kitappla.upload-dir}") String uploadDir,
                        DonationService donationService, RequestService requestService,
                        SwapService swapService, DocumentService documents,
                        HesapSilmeService hesapSilme, app.kitappla.mail.MailService mail) {
        this.documents = documents;
        this.hesapSilme = hesapSilme;
        this.mail = mail;
        this.donationService = donationService;
        this.requestService = requestService;
        this.swapService = swapService;
        this.users = users;
        this.books = books;
        this.donations = donations;
        this.claims = claims;
        this.requests = requests;
        this.swapBooks = swapBooks;
        this.swapOffers = swapOffers;
        this.conversations = conversations;
        this.notifications = notifications;
        this.authTokens = authTokens;
        this.userSessions = userSessions;
        this.documentDir = Path.of(uploadDir, "documents");
    }

    // ---------- Pano ----------

    public AdminStats stats() {
        return new AdminStats(
                users.countByDeletedAtIsNull(),
                users.countByStudentStatus(StudentStatus.APPROVED),
                users.countByStudentStatusAndDocumentPathIsNotNull(StudentStatus.PENDING),
                users.countByBlockedTrueAndDeletedAtIsNull(),
                users.countByAdminTrue(),
                books.count(),
                donations.countByStatus(DonationStatus.OPEN),
                donations.countByStatus(DonationStatus.CLOSED),
                claims.countByStatus(ClaimStatus.MATCHED),
                claims.countByStatus(ClaimStatus.SHIPPED),
                claims.countByStatus(ClaimStatus.DELIVERED),
                requests.countByStatus(RequestStatus.OPEN),
                requests.countByStatus(RequestStatus.FULFILLED),
                swapBooks.countByStatus(SwapBookStatus.OPEN),
                swapOffers.countByStatus(OfferStatus.PENDING),
                swapOffers.countByStatus(OfferStatus.COMPLETED)
        );
    }

    // ---------- Öğrenci belgeleri ----------

    /** Yönetim navigasyonundaki rozet için. */
    public long pendingDocumentCount() {
        return users.countByStudentStatusAndDocumentPathIsNotNull(StudentStatus.PENDING);
    }

    /**
     * Yönetici incelemesi bekleyen belgeler. Okul e-postası doğrulaması bekleyen üyeler de
     * PENDING durumundadır ama incelenecek belgeleri yoktur; onlar bağlantıyla doğrulanır.
     * Listede görünselerdi yönetici doğrulanmamış bir adresi tek tıkla onaylayabilirdi.
     */
    public List<User> pendingDocuments() {
        return users.findByStudentStatusAndDocumentPathIsNotNullOrderByCreatedAtDesc(StudentStatus.PENDING);
    }

    /**
     * İncelemedeki bir belgeyi onaylar; üye öğrenci ayrıcalıklarını kazanır. Belgede kimlik bilgisi
     * bulunduğu ve onaydan sonra gerekmediği için dosya silinir; belge numarası kalır (aynı belgeyle ikinci hesap açılmasın).
     */
    @Transactional
    public User approveStudent(Long userId) {
        User u = pending(userId);
        u.setStudentStatus(StudentStatus.APPROVED);
        // Buraya gelen üyenin okul adresi onaylanmamıştır (onaylansaydı belge beklemezdi). Onaylı hesapta
        // kalırsa adresin gerçek sahibi onu bir daha kullanamaz.
        u.setStudentEmail(null);
        deleteDocument(u);
        users.save(u);
        notifications.notify(u, "belge",
                "Öğrenci belgen onaylandı. Artık bağışlarda 48 saat öncelik ve daha yüksek kota kullanıyorsun.",
                "/profil/ogrenci");
        return u;
    }

    /**
     * Belgeyi reddeder. Reddedilen belge diskte tutulmaz; üye yeni belgeyle
     * tekrar başvurabilir (belge numarası kendisinde kalır).
     */
    @Transactional
    public User rejectStudent(Long userId, String reason) {
        User u = pending(userId);
        String note = reason == null || reason.isBlank() ? null : reason.trim();

        deleteDocument(u);
        u.setStudentStatus(StudentStatus.REJECTED);
        users.save(u);

        notifications.notify(u, "belge", note == null
                ? "Öğrenci belgen doğrulanamadı. Profilinden yeni bir belgeyle tekrar başvurabilirsin."
                : "Öğrenci belgen doğrulanamadı: " + note + (note.matches("(?s).*[.!?…]") ? "" : ".") + " Profilinden tekrar başvurabilirsin.",
                "/profil/ogrenci");
        return u;
    }

    /** Onaylı öğrencilerin listesi (yönetim paneli için). */
    public List<User> approvedStudents() {
        return users.findTop100ByStudentStatusOrderByCreatedAtDesc(StudentStatus.APPROVED);
    }

    /**
     * Öğrenci durumunu iptal eder/kaldırır (mezuniyet, yanlış onay veya sahte belge durumunda).
     * Yüklenmiş belge dosyası varsa diskten silinir.
     */
    @Transactional
    public User revokeStudent(Long userId) {
        User u = users.findByIdForUpdate(userId)
                .orElseThrow(() -> new IllegalStateException("Üye bulunamadı."));
        if (u.getStudentStatus() != StudentStatus.APPROVED && u.getStudentStatus() != StudentStatus.PENDING) {
            throw new IllegalStateException("Bu üye onaylı ya da bekleyen bir öğrenci değil.");
        }
        deleteDocument(u);
        u.setStudentEmail(null);
        u.setStudentStatus(StudentStatus.NONE);
        users.save(u);
        var openTokens = authTokens.findByUserAndTypeAndUsedAtIsNull(u, TokenType.EMAIL_VERIFY);
        if (!openTokens.isEmpty()) {
            java.time.Instant now = java.time.Instant.now();
            openTokens.forEach(t -> t.setUsedAt(now));
            authTokens.saveAll(openTokens);
        }
        notifications.notify(u, "hesap",
                "Öğrenci statün yönetim tarafından kaldırıldı.",
                "/profil/ogrenci");
        return u;
    }


    private User pending(Long userId) {
        User u = users.findByIdForUpdate(userId)
                .orElseThrow(() -> new IllegalStateException("Üye bulunamadı."));
        if (u.getStudentStatus() != StudentStatus.PENDING)
            throw new IllegalStateException("Bu başvuru zaten sonuçlanmış.");
        if (u.getDocumentPath() == null || u.getDocumentPath().isBlank())
            throw new IllegalStateException("Bu üyenin incelenecek belgesi yok; okul e-postasıyla doğrulanıyor.");
        return u;
    }

    /** Belgeyi yalnızca yönetim okuyabilsin diye dosya yolu servis üzerinden çözülür. */
    public Path documentPathOf(Long userId) {
        User u = users.findById(userId)
                .orElseThrow(() -> new IllegalStateException("Üye bulunamadı."));
        if (u.getDocumentPath() == null || u.getDocumentPath().isBlank())
            throw new IllegalStateException("Bu üyenin yüklü belgesi yok.");
        // Dosya adı dışına çıkan yollar (../) kabul edilmez
        Path file = documentDir.resolve(u.getDocumentPath()).normalize();
        if (!file.startsWith(documentDir.normalize()))
            throw new IllegalStateException("Belge yolu geçersiz.");
        if (!Files.isRegularFile(file))
            throw new IllegalStateException("Belge dosyası bulunamadı.");
        return file;
    }

    /** Dosya işlem commit olduktan sonra silinir: geri alınan bir karar belgeyi kaybettirmesin. */
    private void deleteDocument(User u) {
        String dosya = u.getDocumentPath();
        u.setDocumentPath(null);
        if (dosya != null) NotificationService.commitSonrasi(() -> documents.discard(dosya));
    }

    // ---------- Üye yönetimi ----------

    public List<User> searchUsers(String q) {
        return users.ara(Arama.desen(q), org.springframework.data.domain.Limit.of(200));
    }

    /**
     * Askıya alınan üye giriş yapamaz. Karşı tarafı olan süren süreçleri (bağış talepleri,
     * karşılanan istekler, bekleyen/kabul edilmiş takaslar) iptal edilir; karşı tarafın hakkı
     * iade edilir ve kendisine bildirim gider. Askı kaldırılınca iptal edilen süreçler geri gelmez.
     * Askıdaki üyenin açık ilanları keşiften zaten gizlenir (bkz. depo sorguları).
     *
     * @param reason askıya alma gerekçesi; zorunludur ve üyeye e-postayla iletilir (üye giriş yapıp
     *               bildirimi okuyamaz). Askı kaldırılırken kullanılmaz.
     */
    @Transactional
    public User setBlocked(User admin, Long userId, boolean blocked, String reason) {
        String gerekce = blocked ? Metin.kisalt(reason, 300) : null;
        if (blocked && gerekce == null)
            throw new IllegalStateException("Askıya alma gerekçesini yazmalısın; üyeye iletilecek.");
        User u = target(admin, userId, blocked ? "Kendini askıya alamazsın." : "Kendini işleme alamazsın.");
        if (blocked && u.isAdmin())
            throw new IllegalStateException("Yöneticiler askıya alınamaz; önce yetkisini kaldır.");
        if (u.isBlocked() == blocked)
            throw new IllegalStateException(blocked ? "Üye zaten askıda." : "Üye zaten aktif.");

        u.setBlocked(blocked);
        users.save(u);
        if (blocked) {
            donationService.askiyaAlinanUyeninTalepleriniIptalEt(u);
            requestService.askiyaAlinanUyeninIstekleriniKapat(u);
            swapService.askiyaAlinanUyeninTakaslariniIptalEt(u);
            userSessions.expireUserSessions(u.getId());
        }
        if (blocked)
            mail.send(u.getEmail(), "Hesabın askıya alındı", "hesap-askida",
                    java.util.Map.of("ad", u.getName(), "gerekce", gerekce));
        else // Üye çıkış yapmış durumda: uygulama içi bildirimi giriş yapmadan göremez
            mail.send(u.getEmail(), "Hesabın yeniden açıldı", "hesap-aktif", java.util.Map.of("ad", u.getName()));
        notifications.notify(u, "hesap", blocked
                ? "Hesabın yönetim tarafından askıya alındı. Gerekçe: " + gerekce
                : "Hesabının askısı kaldırıldı; tekrar giriş yapabilirsin.",
                "/profil");
        return u;
    }

    @Transactional
    public User setAdmin(User admin, Long userId, boolean makeAdmin) {
        User u = target(admin, userId, "Kendi yetkini değiştiremezsin.");
        if (makeAdmin && u.isBlocked())
            throw new IllegalStateException("Askıdaki üyeye yetki verilemez.");
        if (u.isAdmin() == makeAdmin)
            throw new IllegalStateException(makeAdmin ? "Üye zaten yönetici." : "Üye zaten yönetici değil.");
        if (!makeAdmin && users.countByAdminTrue() <= 1)
            throw new IllegalStateException("Son yöneticinin yetkisi kaldırılamaz.");

        u.setAdmin(makeAdmin);
        users.save(u);
        notifications.notify(u, "hesap", makeAdmin
                ? "Hesabına yönetici yetkisi verildi."
                : "Hesabının yönetici yetkisi kaldırıldı.",
                "/profil");
        return u;
    }

    /**
     * Üyeyi siler; kaydı olan üye anonimleştirilir (bkz. {@link HesapSilmeService}). Üyenin kendi
     * silme talebini iletişimden gönderdiği ya da giriş yapamadığı durumlar içindir.
     */
    @Transactional
    public void deleteUser(User admin, Long userId) {
        User u = target(admin, userId, "Kendi hesabını silemezsin.");
        if (u.isAdmin())
            throw new IllegalStateException("Yönetici silinemez; önce yetkisini kaldır.");
        hesapSilme.sil(u, false);
    }

    private User target(User admin, Long userId, String selfMessage) {
        User u = users.findByIdForUpdate(userId)
                .orElseThrow(() -> new IllegalStateException("Üye bulunamadı."));
        if (admin != null && admin.getId().equals(u.getId()))
            throw new IllegalStateException(selfMessage);
        if (u.isDeleted())
            throw new IllegalStateException("Bu hesap silinmiş.");
        return u;
    }

    // ---------- İçerik moderasyonu ----------

    public List<Donation> openDonations() {
        return donations.findOpenWithDetails(DonationStatus.OPEN);
    }

    @Transactional(readOnly = true)
    public List<DonationView> openDonationViews() {
        return donationService.toViews(openDonations());
    }

    public List<BookRequest> openRequests() {
        return requests.findByStatusWithDetails(RequestStatus.OPEN);
    }

    public List<SwapBook> openSwapBooks() {
        return swapBooks.findByStatusWithDetails(SwapBookStatus.OPEN);
    }

    /**
     * Bağış ilanını yayından kaldırır; verilmiş talepler bozulmasın diye kayıt silinmez.
     * Adedi dolduğu ya da bağışçı kapattığı için kapalı olan bağış da kaldırılabilir: detay
     * sayfası doğrudan bağlantıyla açık kaldığı için uygunsuz içerik yine görünüyordu ve
     * bağışçı ilanı yeniden açabiliyordu.
     */
    @Transactional
    public void removeDonation(Long id, String reason) {
        Donation d = donations.findByIdWithDetailsForUpdate(id)
                .orElseThrow(() -> new IllegalStateException("Bağış bulunamadı."));
        if (d.isRemovedByAdmin())
            throw new IllegalStateException("Bu bağış zaten yayından kaldırılmış.");

        d.setStatus(DonationStatus.CLOSED);
        d.setRemovedByAdmin(true);
        donations.save(d);
        notifications.notify(d.getDonor(), "moderasyon",
                "\"" + d.getBook().getTitle() + "\" bağışın yönetim tarafından yayından kaldırıldı."
                        + suffix(reason),
                "/bagislarim");
    }

    /** Açık isteği kaldırır; henüz kimse karşılamadığı için kayıt tamamen silinir. */
    @Transactional
    public void removeRequest(Long id, String reason) {
        BookRequest r = requests.findByIdWithDetailsForUpdate(id)
                .orElseThrow(() -> new IllegalStateException("İstek bulunamadı."));
        if (r.getStatus() != RequestStatus.OPEN)
            throw new IllegalStateException("Yalnızca karşılanmamış istekler kaldırılabilir.");

        User student = r.getStudent();
        String title = r.getBook().getTitle();
        requests.delete(r);
        notifications.notify(student, "moderasyon",
                "\"" + title + "\" isteğin yönetim tarafından kaldırıldı." + suffix(reason),
                "/isteklerim");
    }

    /**
     * Takas ilanını yayından kaldırır; bekleyen teklifleri reddeder. Aksi hâlde ilan sahibi (ikinci bir hesaptan
     * verdiği) tek bir teklifle uygunsuz ilanı yönetimden koruyabiliyordu. Kapalı ilan da işaretlenir ki yeniden açılamasın.
     */
    @Transactional
    public void removeSwapBook(Long id, String reason) {
        SwapBook s = swapBooks.findByIdWithDetailsForUpdate(id)
                .orElseThrow(() -> new IllegalStateException("Takas ilanı bulunamadı."));
        if (s.isRemovedByAdmin())
            throw new IllegalStateException("Bu ilan zaten yayından kaldırılmış.");
        if (swapOffers.countByBookAndStatuses(s, List.of(OfferStatus.ACCEPTED)) > 0)
            throw new IllegalStateException("İlan kabul edilmiş bir takasa bağlı; önce takas sonuçlanmalı.");
        for (SwapOffer o : swapOffers.findCompeting(OfferStatus.PENDING, -1L, List.of(s))) {
            o.setStatus(OfferStatus.REJECTED);
            o.setDecidedAt(java.time.Instant.now());
            swapOffers.save(o);
            conversations.findByKindAndRefId(ConversationKind.SWAP, o.getId()).ifPresent(k -> {
                k.archive();
                conversations.save(k);
            });
            User digeri = o.getFromUser().getId().equals(s.getUser().getId()) ? o.getToUser() : o.getFromUser();
            notifications.notify(digeri, "swap_rejected",
                    "\"" + s.getBook().getTitle() + "\" takastan kaldırıldığı için ilgili teklif kapandı.",
                    "/takas/takaslarim");
        }

        s.setStatus(SwapBookStatus.CLOSED);
        s.setRemovedByAdmin(true);
        swapBooks.save(s);
        notifications.notify(s.getUser(), "moderasyon",
                "\"" + s.getBook().getTitle() + "\" takas ilanın yönetim tarafından kaldırıldı." + suffix(reason),
                "/takas/kitaplarim");
    }

    private static String suffix(String reason) {
        return reason == null || reason.isBlank() ? "" : " Gerekçe: " + reason.trim();
    }

    public java.util.Optional<User> findUser(Long userId) {
        return users.findById(userId);
    }
}
