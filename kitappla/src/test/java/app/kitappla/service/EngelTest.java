package app.kitappla.service;

import app.kitappla.domain.*;
import app.kitappla.repo.UserRepository;
import app.kitappla.security.AppUserDetails;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Üye engelleme iki yönde de geçerlidir; süren alışverişi iptal etmez. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EngelTest {

    @Autowired EngelService engeller;
    @Autowired DonationService donationService;
    @Autowired RequestService requestService;
    @Autowired SwapService swapService;
    @Autowired MessageService messages;
    @Autowired BookService bookService;
    @Autowired UserRepository users;
    @Autowired MockMvc mvc;

    private User ben, diger;
    private Claim claim;
    private Conversation sohbet;

    @BeforeEach
    void eslesmisIkiUye() {
        ben = mk("Ben");
        diger = mk("Diğer");
        Donation d = donationService.create(diger, book(), 2, TargetLevel.HEPSI, DonationSource.OWN, null);
        claim = donationService.claim(d.getId(), ben);
        sohbet = messages.open(ConversationKind.CLAIM, claim.getId(), ben);
    }

    private User mk(String ad) {
        User u = new User();
        u.setName(ad + " Engel");
        u.setEmail("engel-" + UUID.randomUUID() + "@test.local");
        u.setPasswordHash("x");
        u.setStudentStatus(StudentStatus.APPROVED);
        u.setSchoolLevel(SchoolLevel.UNIVERSITE);
        return users.save(u);
    }

    private Book book() {
        return bookService.findOrCreate("Engel Kitabı " + UUID.randomUUID(), "Yazar", null, null, null, null);
    }

    private void engelle() {
        engeller.engelle(ben, ReportKind.CONVERSATION, sohbet.getId());
    }

    @Test
    void ikiTarafDaYazamazAmaEslesmeSurer() {
        engelle();
        assertThatThrownBy(() -> messages.send(sohbet.getId(), ben, "x")).hasMessage(EngelService.MESAJ_KAPALI);
        assertThatThrownBy(() -> messages.send(sohbet.getId(), diger, "x")).hasMessage(EngelService.MESAJ_KAPALI);
        assertThat(donationService.findClaimsByStudent(ben)).anyMatch(c -> c.getId().equals(claim.getId())
                && c.getStatus() == ClaimStatus.MATCHED);

        engeller.kaldir(ben, engeller.engellediklerim(ben).get(0).getId());
        assertThat(messages.send(sohbet.getId(), diger, "tekrar").getId()).isNotNull();
    }

    @Test
    void ilanlarIkiYondeDeGizlenirVeAlisverisBaslamaz() {
        Donation d = donationService.create(diger, book(), 1, TargetLevel.HEPSI, DonationSource.OWN, null);
        BookRequest istegim = requestService.create(ben, book(), null);
        SwapBook ilani = swapService.open(diger, book(), null);
        SwapBook benimki = swapService.open(ben, book(), null);
        engelle();

        var filtre = new DonationService.Filter(null, d.getBook().getTitle(), true);
        var sayfa = PageRequest.of(0, 10);
        assertThat(donationService.openDonations(filtre, ben, sayfa)).isEmpty();
        assertThat(donationService.openDonations(filtre, mk("Üçüncü"), sayfa)).hasSize(1);
        assertThat(donationService.openDonations(filtre, sayfa)).hasSize(1);
        assertThat(requestService.openRequests(istegim.getBook().getTitle(), diger, sayfa)).isEmpty();
        assertThat(swapService.discover(ben, ilani.getBook().getTitle())).isEmpty();
        assertThat(swapService.discover(diger, benimki.getBook().getTitle())).isEmpty();

        assertThatThrownBy(() -> donationService.claim(d.getId(), ben)).hasMessageContaining("alınamıyor");
        assertThatThrownBy(() -> requestService.fulfill(istegim.getId(), diger, DonationSource.OWN))
                .hasMessageContaining("karşılanamıyor");
        assertThatThrownBy(() -> swapService.offer(ilani.getId(), benimki.getId(), ben, null))
                .hasMessageContaining("takasa açık değil");
    }

    @Test
    void engeldenOnceGelenTeklifKabulEdilemez() {
        SwapBook ilani = swapService.open(diger, book(), null);
        SwapBook benimki = swapService.open(ben, book(), null);
        SwapOffer o = swapService.offer(ilani.getId(), benimki.getId(), ben, null);
        engelle();
        assertThatThrownBy(() -> swapService.accept(o.getId(), diger)).hasMessageContaining("kabul edilemiyor");
    }

    @Test
    void gecersizEngellerReddedilir() {
        assertThatThrownBy(() -> engeller.engelle(ben, ReportKind.USER, diger.getId()))
                .isInstanceOf(IllegalArgumentException.class);
        Donation benim = donationService.create(ben, book(), 1, TargetLevel.HEPSI, DonationSource.OWN, null);
        assertThatThrownBy(() -> engeller.engelle(ben, ReportKind.DONATION, benim.getId())).hasMessageContaining("Kendini");
        User yabanci = mk("Yabancı");
        assertThatThrownBy(() -> engeller.engelle(yabanci, ReportKind.CONVERSATION, sohbet.getId()))
                .hasMessageContaining("sana ait değil");

        diger.setAdmin(true);
        users.save(diger);
        assertThatThrownBy(this::engelle).hasMessageContaining("Yönetim engellenemez");
        diger.setAdmin(false);
        users.save(diger);

        engelle();
        assertThatThrownBy(this::engelle).hasMessageContaining("zaten engelledin");
        Long id = engeller.engellediklerim(ben).get(0).getId();
        assertThatThrownBy(() -> engeller.kaldir(diger, id)).hasMessageContaining("bulunamadı");
    }

    @Test
    void webVeApiUclari() throws Exception {
        var o = user(new AppUserDetails(ben));
        mvc.perform(get("/mesajlar/" + sohbet.getId()).with(o)).andExpect(content().string(containsString("Üyeyi engelle")));
        mvc.perform(post("/engelle/conversation/" + sohbet.getId()).with(o).with(csrf()))
                .andExpect(redirectedUrl("/engellenenler"));
        mvc.perform(get("/engellenenler").with(o)).andExpect(content().string(containsString(diger.getName())));
        mvc.perform(get("/mesajlar/" + sohbet.getId()).with(o))
                .andExpect(content().string(containsString("Engeli kaldır")));
        Long id = engeller.engellediklerim(ben).get(0).getId();
        mvc.perform(get("/api/v1/conversations").with(o))
                .andExpect(jsonPath("$[0].blockId").value(id)).andExpect(jsonPath("$[0].archived").value(false));
        // Engellenen taraf engeli yanıttan öğrenemez
        mvc.perform(get("/api/v1/conversations").with(user(new AppUserDetails(diger))))
                .andExpect(jsonPath("$[0].blockId").doesNotExist());
        mvc.perform(delete("/api/v1/blocks/" + id).with(o).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/blocks").with(o).with(csrf()).contentType("application/json")
                        .content("{\"kind\":\"CLAIM\",\"refId\":" + claim.getId() + "}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.name").value(diger.getName()));
        mvc.perform(get("/api/v1/blocks").with(o)).andExpect(jsonPath("$.length()").value(1));
    }
}
