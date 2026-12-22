package app.kitappla.service;

import app.kitappla.domain.*;
import app.kitappla.repo.*;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Eşzamanlı iki işlemin satır kilidinden sonra güncel durumu gördüğünü <b>gerçek PostgreSQL</b> üzerinde doğrular.
 * H2'de Hibernate farklı SQL ürettiği için aynı hata orada hiç görünmüyordu. Uygulama ayrıca canlıdaki gibi
 * Flyway migrasyonları ve {@code ddl-auto=validate} ile, örnek verisiyle birlikte açılır.
 */
@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate"
})
@ActiveProfiles("test")
@org.springframework.test.annotation.DirtiesContext
class PostgresKilitTest {

    private static EmbeddedPostgres pg;

    @DynamicPropertySource
    static void veritabani(DynamicPropertyRegistry r) throws IOException {
        pg = EmbeddedPostgres.builder().setLocaleConfig("locale", "C").setLocaleConfig("encoding", "UTF8").start();
        r.add("spring.datasource.url", () -> pg.getJdbcUrl("postgres", "postgres"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
    }

    @AfterAll
    static void kapat() throws IOException {
        pg.close();
    }

    @Autowired RequestService requestService;
    @Autowired SwapService swapService;
    @Autowired DonationService donationService;
    @Autowired AdminService adminService;
    @Autowired MessageService messageService;
    @Autowired ReportService reportService;
    @Autowired UserRepository users;
    @Autowired BookRepository books;
    @Autowired BookRequestRepository requests;
    @Autowired SwapOfferRepository offers;
    @Autowired ClaimRepository claims;
    @Autowired TransactionTemplate islem;
    @Autowired JdbcTemplate jdbc;

    private User uye(String ad) {
        User u = new User();
        u.setName(ad);
        u.setEmail(UUID.randomUUID() + "@test.local");
        u.setPasswordHash("x");
        u.setEmailVerified(true);
        u.setStudentStatus(StudentStatus.APPROVED);
        u.setSchoolLevel(SchoolLevel.UNIVERSITE);
        return users.save(u);
    }

    private Book kitap() {
        Book b = new Book();
        b.setTitle("Kilit " + UUID.randomUUID());
        return books.save(b);
    }

    /**
     * {@code ilk} commit etmeden önce {@code ikinci}'yi başka bir bağlantıda başlatır ve onun kilitte beklediğini görür.
     *
     * @return ikinci işlemin hatası; başarılıysa null
     */
    private Throwable cakistir(Runnable ilk, Runnable ikinci) throws Exception {
        CompletableFuture<Throwable> sonuc = new CompletableFuture<>();
        islem.executeWithoutResult(s -> {
            ilk.run();
            Thread t = new Thread(() -> {
                try {
                    ikinci.run();
                    sonuc.complete(null);
                } catch (Throwable e) {
                    sonuc.complete(e);
                }
            });
            t.setDaemon(true);
            t.start();
            for (int i = 0; i < 100; i++) {
                Integer bekleyen = jdbc.queryForObject("select count(*) from pg_locks where not granted", Integer.class);
                if (bekleyen != null && bekleyen > 0) return;
                try {
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
            }
            throw new AssertionError("İkinci işlem kilitte beklemedi");
        });
        return sonuc.get(20, TimeUnit.SECONDS);
    }

    @Test
    void ayniIstegiAyniAndaIkiKisiKarsilayamaz() throws Exception {
        BookRequest r = requestService.create(uye("İsteyen"), kitap(), null);
        User a = uye("A");
        User b = uye("B");

        Throwable hata = cakistir(() -> requestService.fulfill(r.getId(), a, DonationSource.OWN),
                () -> requestService.fulfill(r.getId(), b, DonationSource.OWN));

        assertThat(hata).isInstanceOf(IllegalStateException.class);
        assertThat(requests.findByIdWithDetails(r.getId()).orElseThrow().getFulfilledBy().getId()).isEqualTo(a.getId());
    }

    @Test
    void ikiTarafAyniAndaOnaylayincaTakasTamamlanir() throws Exception {
        User a = uye("A");
        User b = uye("B");
        SwapBook hedef = swapService.open(b, kitap(), null);
        SwapBook verilen = swapService.open(a, kitap(), null);
        SwapOffer o = swapService.offer(hedef.getId(), verilen.getId(), a, null);
        swapService.accept(o.getId(), b);
        swapService.arrange(o.getId(), a, new MeetingRequest(null, "Kütüphane", Instant.now().plus(1, ChronoUnit.HOURS)));

        assertThat(cakistir(() -> swapService.ship(o.getId(), a), () -> swapService.ship(o.getId(), b))).isNull();

        SwapOffer son = offers.findByIdWithDetails(o.getId()).orElseThrow();
        assertThat(son.getFromShippedAt()).isNotNull();
        assertThat(son.getToShippedAt()).isNotNull();
        assertThat(son.getStatus()).isEqualTo(OfferStatus.COMPLETED);
    }

    @Test
    void teslimAlinirkenGelinmediBildirilemez() throws Exception {
        User bagisci = uye("Bağışçı");
        User alici = uye("Alıcı");
        Donation d = donationService.create(bagisci, kitap(), 1, TargetLevel.HEPSI, DonationSource.OWN, null);
        Claim c = donationService.claim(d.getId(), alici);
        donationService.arrange(c.getId(), bagisci, new MeetingRequest(null, "Kantin", Instant.now().minusSeconds(60)));
        // "Gelmedi" yalnızca onaylı buluşmada bildirilebilir
        Claim onayli = claims.findByIdWithDetails(c.getId()).orElseThrow();
        onayli.getMeeting().setConfirmedAt(Instant.now());
        claims.save(onayli);

        Throwable hata = cakistir(() -> donationService.deliver(c.getId(), alici),
                () -> donationService.noShow(c.getId(), bagisci));

        assertThat(hata).isInstanceOf(IllegalStateException.class);
        assertThat(claims.findByIdWithDetails(c.getId()).orElseThrow().getStatus()).isEqualTo(ClaimStatus.DELIVERED);
        assertThat(users.findById(alici.getId()).orElseThrow().getNoShowCount()).isZero();
    }

    @Test
    void sikayetSohbetiOlanUyeSilinebilir() {
        User yonetici = users.findFirstByAdminTrueOrderByIdAsc().orElseThrow();
        User sikayetci = uye("Şikâyetçi");
        User hedef = uye("Hedef");
        Donation d = donationService.create(hedef, kitap(), 1, TargetLevel.HEPSI, DonationSource.OWN, null);
        Report r = reportService.create(sikayetci, ReportKind.DONATION, d.getId(), ReportReason.values()[0], "not");
        Conversation s = messageService.open(ConversationKind.REPORT, r.getId(), sikayetci);
        messageService.send(s.getId(), sikayetci, "Merhaba");

        adminService.deleteUser(yonetici, sikayetci.getId());

        assertThat(users.findById(sikayetci.getId())).isEmpty();
    }

    @Autowired HesapSilmeService hesapSilme;
    @Autowired EngelService engeller;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder encoder;

    /** Hesap silmenin toplu güncellemeleri ve engel süzgeçleri Postgres'te de çalışmalı. */
    @Test
    void engelVeHesapSilmePostgresteCalisir() {
        User bagisci = uye("Pg Bağışçı");
        bagisci.setPasswordHash(encoder.encode("sifre12345"));
        users.save(bagisci);
        User alici = uye("Pg Alıcı");
        Book kitap = new Book();
        kitap.setTitle("Pg Kitap " + UUID.randomUUID());
        books.save(kitap);
        Donation d = donationService.create(bagisci, kitap, 2, TargetLevel.HEPSI, DonationSource.OWN, "x");
        Claim c = donationService.claim(d.getId(), alici);
        donationService.arrange(c.getId(), bagisci,
                new MeetingRequest(null, "Kapı", Instant.now().plus(1, ChronoUnit.DAYS)));
        Conversation s = messageService.open(ConversationKind.CLAIM, c.getId(), bagisci);
        messageService.send(s.getId(), bagisci, "Merhaba");
        requestService.create(bagisci, kitap, "istek");
        swapService.open(bagisci, kitap, "not");

        engeller.engelle(alici, ReportKind.CLAIM, c.getId());
        var sayfa = org.springframework.data.domain.PageRequest.of(0, 5);
        assertThat(donationService.openDonations(
                new DonationService.Filter(null, kitap.getTitle(), true), alici, sayfa)).isEmpty();
        assertThat(requestService.openRequests(kitap.getTitle(), alici, sayfa)).isEmpty();
        assertThat(swapService.discover(alici, kitap.getTitle())).isEmpty();

        hesapSilme.kendiHesabiniSil(bagisci, "sifre12345");
        assertThat(users.findById(bagisci.getId()).orElseThrow().getName()).isEqualTo(User.SILINMIS_AD);
        assertThat(claims.findById(c.getId()).orElseThrow().getStatus()).isEqualTo(ClaimStatus.CANCELLED);
        assertThat(adminService.searchUsers("Pg Bağışçı")).isEmpty();
    }
}
