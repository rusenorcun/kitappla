package app.kitappla.service;

import app.kitappla.domain.*;
import app.kitappla.mail.MailMessage;
import app.kitappla.mail.MailService;
import app.kitappla.repo.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Hesap silme: kişisel bilgi kalkar, karşı tarafın geçmişi ve hakları korunur. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class HesapSilmeTest {

    private static final String SIFRE = "sifre12345";

    @Autowired HesapSilmeService hesapSilme;
    @Autowired DonationService donationService;
    @Autowired RequestService requestService;
    @Autowired SwapService swapService;
    @Autowired MessageService messages;
    @Autowired ReportService reports;
    @Autowired EngelService engeller;
    @Autowired BookService bookService;
    @Autowired UserService userService;
    @Autowired MailService mail;
    @Autowired PasswordEncoder encoder;
    @Autowired UserRepository users;
    @Autowired ClaimRepository claims;
    @Autowired DonationRepository donations;
    @Autowired BookRequestRepository requests;
    @Autowired SwapBookRepository swapBooks;
    @Autowired NotificationRepository notifications;
    @Autowired ConversationRepository conversations;
    @Autowired MessageRepository messageRepo;
    @Autowired ReportRepository reportRepo;
    @Autowired MockMvc mvc;

    private User mk(String ad) {
        User u = new User();
        u.setName(ad + " " + UUID.randomUUID().toString().replaceAll("[^a-f]", ""));
        u.setEmail("silme-" + UUID.randomUUID() + "@test.local");
        u.setPasswordHash(encoder.encode(SIFRE));
        u.setPhone("05551112233");
        u.setSchool(School.ATATURK_UNIVERSITESI);
        u.setDocumentNo("BLG-" + UUID.randomUUID());
        u.setStudentStatus(StudentStatus.APPROVED);
        u.setSchoolLevel(SchoolLevel.UNIVERSITE);
        return users.save(u);
    }

    private Book book() {
        return bookService.findOrCreate("Silme Kitabı " + UUID.randomUUID(), "Yazar", null, null, null, null);
    }

    private Claim eslesme(User bagisci, User alici) {
        Donation d = donationService.create(bagisci, book(), 1, TargetLevel.HEPSI, DonationSource.OWN, "Açıklamam");
        return donationService.claim(d.getId(), alici);
    }

    private User taze(User u) {
        return users.findById(u.getId()).orElseThrow();
    }

    @Test
    void kaydiOlmayanUyeTamamenSilinir() {
        User u = mk("Kayıtsız");
        hesapSilme.kendiHesabiniSil(u, SIFRE);
        assertThat(users.findById(u.getId())).isEmpty();
        assertThat(mail.outbox()).extracting(MailMessage::to).contains(u.getEmail());
    }

    @Test
    void yanlisSifreVeYoneticiReddedilir() {
        User u = mk("Yanlış");
        assertThatThrownBy(() -> hesapSilme.kendiHesabiniSil(u, "baska")).hasMessageContaining("Şifren hatalı");
        assertThat(taze(u).isDeleted()).isFalse();

        User y = mk("Yönetici");
        y.setAdmin(true);
        users.save(y);
        assertThatThrownBy(() -> hesapSilme.kendiHesabiniSil(y, SIFRE)).hasMessageContaining("Yönetici hesabı");
    }

    @Test
    void surenEslesmeIptalOlurKisiselBilgiKalkar() {
        User bagisci = mk("Bağışçı");
        User alici = mk("Alıcı");
        String eskiAd = bagisci.getName();
        String eskiEposta = bagisci.getEmail();
        Claim c = eslesme(bagisci, alici);
        donationService.arrange(c.getId(), bagisci, new MeetingRequest(null, "Evimin önü", Instant.now().plusSeconds(7200)));
        Conversation s = messages.open(ConversationKind.CLAIM, c.getId(), bagisci);
        messages.send(s.getId(), alici, "Merhaba");
        messages.send(s.getId(), bagisci, "Numaram 0555");

        hesapSilme.kendiHesabiniSil(bagisci, SIFRE);

        User kalan = taze(bagisci);
        assertThat(kalan.getName()).isEqualTo(User.SILINMIS_AD);
        assertThat(kalan.getEmail()).endsWith("@silinmis.invalid");
        assertThat(kalan.getPhone()).isNull();
        assertThat(kalan.getSchool()).isNull();
        assertThat(kalan.getDocumentNo()).isNull();
        assertThat(kalan.isStudent()).isFalse();
        assertThat(kalan.isBlocked()).isTrue();
        assertThat(encoder.matches(SIFRE, kalan.getPasswordHash())).isFalse();
        assertThat(users.findByEmail(eskiEposta)).isEmpty();   // aynı adresle yeniden üye olunabilir

        Claim iptal = claims.findByIdWithDetails(c.getId()).orElseThrow();
        assertThat(iptal.getStatus()).isEqualTo(ClaimStatus.CANCELLED);
        assertThat(iptal.getMeeting().getNote()).isNull();
        Donation d = donations.findById(c.getDonation().getId()).orElseThrow();
        assertThat(d.getStatus()).isEqualTo(DonationStatus.CLOSED);
        assertThat(d.getDescription()).isNull();

        Conversation arsiv = conversations.findByIdWithUsers(s.getId()).orElseThrow();
        assertThat(arsiv.isArchived()).isTrue();
        assertThat(arsiv.getLastMessage()).isEqualTo(SohbetTemizligi.YER_TUTUCU);
        assertThat(messageRepo.findByConversation(arsiv)).extracting(Message::getBody)
                .containsExactly("Merhaba", SohbetTemizligi.YER_TUTUCU);

        var bildirimler = notifications.findTop50ByUserOrderByCreatedAtDesc(alici);
        assertThat(bildirimler).extracting(Notification::getMessage)
                .noneMatch(m -> m.contains(eskiAd) || m.contains("0555"))
                .anyMatch(m -> m.contains("hesabını sildiği için buluşma iptal edildi"));
        assertThat(notifications.findTop50ByUserOrderByCreatedAtDesc(bagisci)).isEmpty();
    }

    @Test
    void tamamlanmisAlisverisKalirVeYeniSohbetAcilamaz() {
        User bagisci = mk("Teslim eden");
        User alici = mk("Teslim alan");
        Claim c = eslesme(bagisci, alici);
        donationService.arrange(c.getId(), bagisci, new MeetingRequest(null, "Kapı", Instant.now().plusSeconds(7200)));
        donationService.deliver(c.getId(), alici);

        hesapSilme.kendiHesabiniSil(bagisci, SIFRE);

        assertThat(claims.findById(c.getId()).orElseThrow().getStatus()).isEqualTo(ClaimStatus.DELIVERED);
        assertThat(donationService.findClaimsByStudent(alici)).anySatisfy(k ->
                assertThat(k.getDonation().getDonor().getName()).isEqualTo(User.SILINMIS_AD));
        assertThatThrownBy(() -> messages.open(ConversationKind.CLAIM, c.getId(), alici))
                .hasMessageContaining("hesabını sildiği için");
    }

    @Test
    void degistirilenAdVeIptalEdilenIslemBildirimlerdeKalmaz() {
        User bagisci = mk("Kalan");
        User alici = mk("Eski Ad");
        String eskiAd = alici.getName();
        Claim c = eslesme(bagisci, alici);
        donationService.cancelClaim(c.getId(), alici);   // talep satırı silinir, bildirim kalır

        User yeni = userService.updateProfile(alici, "Yeni Ad", null, null, null);
        assertThat(notifications.findTop50ByUserOrderByCreatedAtDesc(bagisci)).extracting(Notification::getMessage)
                .hasSize(2).allMatch(m -> m.startsWith("Yeni Ad, ")).noneMatch(m -> m.contains(eskiAd));

        hesapSilme.kendiHesabiniSil(yeni, SIFRE);
        assertThat(users.findById(alici.getId())).isEmpty();
        assertThat(notifications.findTop50ByUserOrderByCreatedAtDesc(bagisci)).extracting(Notification::getMessage)
                .hasSize(2).allMatch(m -> m.startsWith(User.SILINMIS_AD + ", "));
    }

    @Test
    void acikIlanlarKapanir() {
        User u = mk("İlan sahibi");
        BookRequest r = requestService.create(u, book(), "Lazım");
        SwapBook s = swapService.open(u, book(), "Not");

        hesapSilme.kendiHesabiniSil(u, SIFRE);

        BookRequest kapali = requests.findById(r.getId()).orElseThrow();
        assertThat(kapali.getStatus()).isEqualTo(RequestStatus.CANCELLED);
        assertThat(kapali.getDescription()).isNull();
        SwapBook ilan = swapBooks.findById(s.getId()).orElseThrow();
        assertThat(ilan.getStatus()).isEqualTo(SwapBookStatus.CLOSED);
        assertThat(ilan.getNote()).isNull();
    }

    @Test
    void acikSikayetVarkenMesajlarKararaKadarBekler() {
        User kotu = mk("Şikâyet edilen");
        User magdur = mk("Şikâyet eden");
        User yonetici = mk("İnceleyen");
        yonetici.setAdmin(true);
        users.save(yonetici);
        Claim c = eslesme(kotu, magdur);
        Conversation s = messages.open(ConversationKind.CLAIM, c.getId(), kotu);
        messages.send(s.getId(), kotu, "Hakaret");
        Report r = reports.create(magdur, ReportKind.CONVERSATION, s.getId(), ReportReason.values()[0], null);

        hesapSilme.kendiHesabiniSil(kotu, SIFRE);
        assertThat(messageRepo.findByConversation(s)).extracting(Message::getBody).containsExactly("Hakaret");

        reports.resolve(r.getId(), yonetici, true, null);
        assertThat(messageRepo.findByConversation(s)).extracting(Message::getBody)
                .containsExactly(SohbetTemizligi.YER_TUTUCU);
    }

    @Test
    void sikayetEdenSilinirseNotuVeYazismasiKararlaKalkar() {
        User sikayetci = mk("Ayrılan şikâyetçi");
        User diger = mk("Diğer");
        User yonetici = mk("Karar veren");
        yonetici.setAdmin(true);
        users.save(yonetici);
        eslesme(diger, sikayetci);
        Donation d = donationService.create(diger, book(), 1, TargetLevel.HEPSI, DonationSource.OWN, null);
        Report r = reports.create(sikayetci, ReportKind.DONATION, d.getId(), ReportReason.values()[0], "Notum");
        Conversation s = messages.open(ConversationKind.REPORT, r.getId(), sikayetci);
        messages.send(s.getId(), sikayetci, "Ek bilgi");

        hesapSilme.kendiHesabiniSil(sikayetci, SIFRE);
        assertThat(reportRepo.findById(r.getId()).orElseThrow().getNote()).isEqualTo("Notum");

        reports.resolve(r.getId(), yonetici, false, null);
        assertThat(reportRepo.findById(r.getId()).orElseThrow().getNote()).isNull();
        assertThat(conversations.findById(s.getId())).isEmpty();
    }

    @Test
    void engelKayitlariSilmeyiEngellemez() {
        User a = mk("Engelleyen");
        User b = mk("Engellenen");
        Claim c = eslesme(a, b);
        engeller.engelle(b, ReportKind.CLAIM, c.getId());
        hesapSilme.kendiHesabiniSil(a, SIFRE);
        assertThat(engeller.engellediklerim(b)).isEmpty();
    }

    // ---------- Uçlar ----------

    @Test
    void webdenSilinceGiriseYonlenir() throws Exception {
        User u = mk("Web");
        mvc.perform(get("/profil/sil").with(user(new app.kitappla.security.AppUserDetails(u))))
                .andExpect(status().isOk());
        mvc.perform(post("/profil/sil").with(user(new app.kitappla.security.AppUserDetails(u))).with(csrf())
                        .param("password", "yanlis"))
                .andExpect(redirectedUrl("/profil/sil")).andExpect(flash().attributeExists("hata"));
        mvc.perform(post("/profil/sil").with(user(new app.kitappla.security.AppUserDetails(u))).with(csrf())
                        .param("password", SIFRE))
                .andExpect(redirectedUrl("/login?hesap-silindi"));
        assertThat(users.findById(u.getId())).isEmpty();
        mvc.perform(get("/login").param("hesap-silindi", "")).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Hesabın silindi")));
        // Hatalı giriş, kayıt ve şifre sıfırlama da bu sayfaya döner; orada bu ileti çıkmamalı
        mvc.perform(get("/login").param("error", ""))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("Hesabın silindi"))));
    }

    @Test
    void epostasiDogrulanmamisUyeDeMobildenSilebilir() throws Exception {
        User u = mk("Mobil");
        u.setEmailVerified(false);
        users.save(u);
        mvc.perform(post("/api/v1/me/deletion").with(user(new app.kitappla.security.AppUserDetails(u))).with(csrf())
                        .contentType("application/json").content("{\"password\":\"" + SIFRE + "\"}"))
                .andExpect(status().isNoContent());
        assertThat(users.findById(u.getId())).isEmpty();
    }
}
