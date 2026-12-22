package app.kitappla.service;

import app.kitappla.domain.*;
import app.kitappla.repo.*;
import app.kitappla.security.AppUserDetails;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Buluşma iki tarafın onayıyla kesinleşir; onaylı buluşma tek taraflı değiştirilemez. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BulusmaOnayiTest {

    @Autowired DonationService donationService;
    @Autowired RequestService requestService;
    @Autowired SwapService swapService;
    @Autowired NotificationService notifications;
    @Autowired QuotaService quotas;
    @Autowired UserRepository users;
    @Autowired BookRepository books;
    @Autowired ClaimRepository claims;
    @Autowired BookRequestRepository requests;
    @Autowired SwapOfferRepository offers;
    @Autowired MockMvc mvc;

    private User donor;
    private User alici;
    private Long id;

    @BeforeEach
    void kur() {
        donor = uye("Bağışçı");
        alici = uye("Alıcı");
        Donation d = donationService.create(donor, kitap(), 1, TargetLevel.HEPSI, DonationSource.OWN, null);
        id = donationService.claim(d.getId(), alici).getId();
    }

    private User uye(String isim) {
        User u = new User();
        u.setName(isim);
        u.setEmail(UUID.randomUUID() + "@test.local");
        u.setPasswordHash("x");
        u.setStudentStatus(StudentStatus.APPROVED);
        u.setSchoolLevel(SchoolLevel.LISE);
        return users.save(u);
    }

    private Book kitap() {
        Book b = new Book();
        b.setTitle("Kitap " + UUID.randomUUID());
        return books.save(b);
    }

    private static MeetingRequest saat(String yer, int saatSonra) {
        return new MeetingRequest(null, yer, Instant.now().plus(saatSonra, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MINUTES));
    }

    private Meeting bulusma() {
        return claims.findByIdWithDetails(id).orElseThrow().getMeeting();
    }

    private void degistir(java.util.function.Consumer<Meeting> degisiklik) {
        Claim c = claims.findByIdWithDetails(id).orElseThrow();
        degisiklik.accept(c.getMeeting());
        claims.save(c);
    }

    private void onayliKur() {
        donationService.arrange(id, donor, saat("Kütüphane", 3));
        donationService.confirmMeeting(id, alici, bulusma().getApprovalToken());
    }

    private void bildirimVar(User kime, String tur, String metin) {
        assertThat(notifications.latest(kime)).anyMatch(n -> n.getType().equals(tur) && n.getMessage().contains(metin));
    }

    @Test
    void ilkOneriKarsiTarafOnaylayincaKesinlesir() {
        donationService.arrange(id, donor, saat("Kütüphane", 3));
        Meeting m = bulusma();
        assertThat(m.isConfirmed()).isFalse();
        assertThat(m.isAwaiting(alici.getId())).isTrue();
        assertThat(m.isAwaiting(donor.getId())).isFalse();
        bildirimVar(alici, "meeting_arranged", "Onayladığında");

        assertThatThrownBy(() -> donationService.confirmMeeting(id, donor, m.getApprovalToken()))
                .hasMessageContaining("Kendi önerini");
        donationService.confirmMeeting(id, alici, m.getApprovalToken());

        assertThat(bulusma().isConfirmed()).isTrue();
        assertThat(bulusma().getApprovalToken()).isNull();
        bildirimVar(donor, "meeting_confirmed", "onayladı");
    }

    @Test
    void karsiTarafBaskaSaatOnerinceOnayDigerineGecer() {
        donationService.arrange(id, donor, saat("Kütüphane", 3));
        donationService.arrange(id, alici, saat("Kantin", 5));
        assertThat(bulusma().getPlaceText()).contains("Kantin");
        assertThat(bulusma().isAwaiting(donor.getId())).isTrue();
        assertThat(bulusma().isChangePending()).isFalse();
    }

    @Test
    void onayliBulusmaninDegisikligiIstekOlarakBeklerVeKabulEdilinceUygulanir() {
        onayliKur();
        degistir(m -> m.setRemindedAt(Instant.now()));
        Instant eski = bulusma().getAt();
        MeetingRequest yeni = saat("Kantin", 26);
        donationService.arrange(id, alici, yeni);

        assertThat(bulusma().getAt()).isEqualTo(eski);
        assertThat(bulusma().isConfirmed()).isTrue();
        assertThat(bulusma().isAwaiting(donor.getId())).isTrue();
        bildirimVar(donor, "meeting_change", "değiştirmek istiyor");

        donationService.confirmMeeting(id, donor, bulusma().getApprovalToken());
        assertThat(bulusma().getAt()).isEqualTo(yeni.at());
        assertThat(bulusma().getPlaceText()).contains("Kantin");
        assertThat(bulusma().isConfirmed()).isTrue();
        assertThat(bulusma().isChangePending()).isFalse();
        assertThat(bulusma().getRemindedAt()).as("yeni saat için yeniden hatırlatılmalı").isNull();
    }

    @Test
    void reddedilenVeGeriCekilenIstekteEskiBulusmaKalir() {
        onayliKur();
        Instant eski = bulusma().getAt();

        donationService.arrange(id, alici, saat("Kantin", 26));
        donationService.dismissMeetingChange(id, donor, bulusma().getApprovalToken());
        assertThat(bulusma().getAt()).isEqualTo(eski);
        assertThat(bulusma().isChangePending()).isFalse();
        bildirimVar(alici, "meeting_change_closed", "kabul etmedi");

        donationService.arrange(id, alici, saat("Kantin", 26));
        donationService.dismissMeetingChange(id, alici, bulusma().getApprovalToken());
        assertThat(bulusma().isConfirmed()).isTrue();
        bildirimVar(donor, "meeting_change_closed", "geri çekti");
        assertThatThrownBy(() -> donationService.dismissMeetingChange(id, donor, "1"))
                .hasMessageContaining("Bekleyen bir değişiklik");
    }

    @Test
    void gorulmeyenOneriOnaylanamaz() throws Exception {
        donationService.arrange(id, donor, saat("Kütüphane", 3));
        String eski = bulusma().getApprovalToken();
        Thread.sleep(5);
        donationService.arrange(id, donor, saat("Kantin", 4));
        assertThatThrownBy(() -> donationService.confirmMeeting(id, alici, eski)).hasMessageContaining("Öneri bu arada değişti");
        assertThat(bulusma().isConfirmed()).isFalse();
    }

    @Test
    void saatiGecenOneriOnaylanamaz() {
        donationService.arrange(id, donor, saat("Kütüphane", 3));
        degistir(m -> m.setAt(Instant.now().minusSeconds(60)));
        assertThatThrownBy(() -> donationService.confirmMeeting(id, alici, bulusma().getApprovalToken()))
                .hasMessageContaining("saat geçti");
    }

    @Test
    void gelmeyenTarafSaatiDegistirerekYaDaIptalEderekKacamaz() {
        onayliKur();
        degistir(m -> m.setAt(Instant.now().minus(1, ChronoUnit.HOURS)));
        donationService.arrange(id, alici, saat("Kantin", 26));
        assertThatThrownBy(() -> donationService.cancelClaim(id, alici)).hasMessageContaining("saati geçtiği için");

        donationService.noShow(id, donor);
        assertThat(claims.findById(id).orElseThrow().getStatus()).isEqualTo(ClaimStatus.NO_SHOW);
        assertThat(users.findById(alici.getId()).orElseThrow().getNoShowCount()).isEqualTo(1);
    }

    @Test
    void onaylanmamisBulusmadaCezaVerilmezAmaKayitKapatilabilir() {
        long oncekiKota = quotas.quotaFor(alici).weeklyUsed();
        donationService.arrange(id, donor, saat("Kütüphane", 3));
        degistir(m -> m.setAt(Instant.now().minus(1, ChronoUnit.HOURS)));

        assertThatThrownBy(() -> donationService.noShow(id, alici)).hasMessageContaining("onaylamadın");
        assertThatThrownBy(() -> donationService.noShow(id, donor)).hasMessageContaining("24 saat");

        degistir(m -> m.setArrangedAt(Instant.now().minus(25, ChronoUnit.HOURS)));
        donationService.noShow(id, donor);
        assertThat(claims.findById(id).orElseThrow().getStatus()).isEqualTo(ClaimStatus.CANCELLED);
        assertThat(users.findById(alici.getId()).orElseThrow().getNoShowCount()).isZero();
        assertThat(quotas.quotaFor(alici).weeklyUsed()).isEqualTo(oncekiKota - 1);
        bildirimVar(alici, "meeting_unanswered", "yanıt gelmediği");
    }

    @Test
    void onayZorunlulugundanOnceAyarlananBulusmaGecerliSayilir() {
        donationService.arrange(id, donor, saat("Kütüphane", 3));
        degistir(m -> m.setSetBy(null));
        assertThat(bulusma().isConfirmed()).isTrue();
        assertThat(bulusma().getApprovalToken()).isNull();
        donationService.arrange(id, alici, saat("Kantin", 5));
        assertThat(bulusma().isChangePending()).isTrue();
    }

    @Test
    void istekteOnayaKadarVazgecilebilirYanitsizOneriCezasizKapanir() {
        BookRequest r = requestService.create(alici, kitap(), null);
        requestService.fulfill(r.getId(), donor, DonationSource.OWN);
        BookRequest a = requestService.arrange(r.getId(), donor, saat("Kantin", 3));
        requestService.confirmMeeting(r.getId(), alici, a.getMeeting().getApprovalToken());
        assertThatThrownBy(() -> requestService.cancelFulfillment(r.getId(), alici)).hasMessageContaining("onaylandıktan sonra");

        BookRequest r2 = requestService.create(alici, kitap(), null);
        requestService.fulfill(r2.getId(), donor, DonationSource.OWN);
        requestService.arrange(r2.getId(), donor, saat("Kantin", 3));
        requestService.cancelFulfillment(r2.getId(), donor);
        assertThat(requestService.view(r2.getId()).orElseThrow().getStatus()).isEqualTo(RequestStatus.OPEN);

        requestService.fulfill(r2.getId(), donor, DonationSource.OWN);
        requestService.arrange(r2.getId(), donor, saat("Kantin", 3));
        BookRequest k = requestService.view(r2.getId()).orElseThrow();
        k.getMeeting().setAt(Instant.now().minus(1, ChronoUnit.HOURS));
        k.getMeeting().setArrangedAt(Instant.now().minus(25, ChronoUnit.HOURS));
        requests.save(k);
        requestService.noShow(r2.getId(), donor);
        BookRequest son = requestService.view(r2.getId()).orElseThrow();
        assertThat(son.getStatus()).isEqualTo(RequestStatus.OPEN);
        assertThat(son.getMeeting().isArranged()).isFalse();
        assertThat(users.findById(alici.getId()).orElseThrow().getNoShowCount()).isZero();
    }

    @Test
    void takastaDegisiklikOnaylanirVeYanitsizOneriCezasizKapanir() {
        SwapBook a = swapService.open(donor, kitap(), null);
        SwapBook b = swapService.open(alici, kitap(), null);
        Long o = swapService.offer(a.getId(), b.getId(), alici, null).getId();
        swapService.accept(o, donor);
        String token = swapService.arrange(o, donor, saat("Yemekhane", 3)).getMeeting().getApprovalToken();
        swapService.confirmMeeting(o, alici, token);
        MeetingRequest yeni = saat("Kantin", 26);
        swapService.confirmMeeting(o, donor, swapService.arrange(o, alici, yeni).getMeeting().getApprovalToken());
        SwapOffer k = offers.findByIdWithDetails(o).orElseThrow();
        assertThat(k.getMeeting().getAt()).isEqualTo(yeni.at());

        k.getMeeting().setConfirmedAt(null);
        k.getMeeting().setAt(Instant.now().minus(1, ChronoUnit.HOURS));
        k.getMeeting().setArrangedAt(Instant.now().minus(25, ChronoUnit.HOURS));
        offers.save(k);
        swapService.noShow(o, alici);
        assertThat(swapService.viewBook(a.getId()).orElseThrow().getStatus()).isEqualTo(SwapBookStatus.OPEN);
        assertThat(users.findById(donor.getId()).orElseThrow().getNoShowCount()).isZero();
    }

    // ---------- Web ----------

    @Test
    void sayfadaYalnizcaKararVerecekTarafOnaylayabilir() throws Exception {
        onayliKur();
        donationService.arrange(id, alici, saat("Kantin", 26));
        String uc = "/bulusma/bagis/" + id;

        mvc.perform(get("/bagislarim").with(user(new AppUserDetails(donor)))).andExpect(status().isOk())
                .andExpect(content().string(containsString(uc + "/onayla")))
                .andExpect(content().string(containsString("Kantin")));
        mvc.perform(get("/aldiklarim").with(user(new AppUserDetails(alici)))).andExpect(status().isOk())
                .andExpect(content().string(not(containsString(uc + "/onayla"))))
                .andExpect(content().string(containsString("İsteği geri çek")));

        mvc.perform(post(uc + "/onayla").with(user(new AppUserDetails(donor))).with(csrf())
                        .param("oneri", bulusma().getApprovalToken()).param("geri", "/bagislarim"))
                .andExpect(redirectedUrl("/bagislarim")).andExpect(flash().attributeExists("basari"));
        assertThat(bulusma().getPlaceText()).contains("Kantin");
    }

    @Test
    void ucuncuKisiKararVeremez() throws Exception {
        donationService.arrange(id, donor, saat("Kütüphane", 3));
        User yabanci = uye("Yabancı");
        mvc.perform(post("/bulusma/bagis/" + id + "/onayla").with(user(new AppUserDetails(yabanci))).with(csrf())
                .param("oneri", bulusma().getApprovalToken())).andExpect(flash().attributeExists("hata"));
        assertThat(bulusma().isConfirmed()).isFalse();
    }
}
