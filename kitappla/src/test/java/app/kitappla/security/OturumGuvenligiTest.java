package app.kitappla.security;

import app.kitappla.domain.User;
import app.kitappla.repo.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Oturum sınırı, çıkış çerezleri, CSRF çerezi ve H2 muafiyeti sertleştirmeleri. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OturumGuvenligiTest {

    private static final String PAROLA = "gucluparola123";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder encoder;

    private String email;

    @BeforeEach
    void setUp() {
        email = "oturum-" + UUID.randomUUID() + "@test.local";
        User u = new User();
        u.setName("Oturum Test");
        u.setEmail(email);
        u.setPasswordHash(encoder.encode(PAROLA));
        users.save(u);
    }

    private MvcResult girisYap(boolean hatirla, boolean https) throws Exception {
        var istek = post("/login").with(csrf()).secure(https)
                .param("email", email).param("password", PAROLA);
        if (hatirla) istek.param("remember-me", "on");
        return mvc.perform(istek).andExpect(redirectedUrl("/panom")).andReturn();
    }

    @Test
    void dorduncuGirisEnEskiOturumuDusurur() throws Exception {
        List<MockHttpSession> oturumlar = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            oturumlar.add((MockHttpSession) girisYap(false, false).getRequest().getSession());
        }
        // Sınır 3: ilk oturum geçersiz sayılıp girişe yönlendirilir, diğerleri çalışır.
        mvc.perform(get("/panom").session(oturumlar.get(0))).andExpect(redirectedUrl("/login?oturum-doldu"));
        for (int i = 1; i < 4; i++) {
            mvc.perform(get("/panom").session(oturumlar.get(i))).andExpect(status().isOk());
        }
    }

    @Test
    void cikistaOturumVeHatirlaCerezleriLaxSecureHttpOnlyIleSilinir() throws Exception {
        MvcResult giris = girisYap(true, true);
        MockHttpSession oturum = (MockHttpSession) giris.getRequest().getSession();

        MvcResult cikis = mvc.perform(post("/logout").with(csrf()).secure(true).session(oturum))
                .andExpect(redirectedUrl("/?cikis")).andReturn();

        List<String> basliklar = cikis.getResponse().getHeaders("Set-Cookie");
        for (String ad : List.of("KITAPPLA_SESSION", KitapplaRememberMeServices.REMEMBER_ME_COOKIE_NAME)) {
            assertThat(basliklar).as(ad + " silme başlığı")
                    .anySatisfy(h -> {
                        assertThat(h).startsWith(ad + "=;");
                        assertThat(h).contains("Max-Age=0").contains("HttpOnly").contains("Secure")
                                .containsIgnoringCase("SameSite=Lax").contains("Path=/");
                    });
        }
    }

    @Test
    void webCsrfJetonuCerezdeDegilOturumdaTutulur() throws Exception {
        // Jeton çerezde olsaydı HttpOnly/SameSite/Secure bayrakları gerekirdi; burada çerez hiç yok
        // (HTMX/Thymeleaf jetonu <meta>'dan okur), yani JS'in okuyabildiği bir CSRF çerezi sızmaz.
        MvcResult sonuc = mvc.perform(get("/login").secure(true)).andExpect(status().isOk()).andReturn();
        assertThat(sonuc.getResponse().getCookies())
                .noneMatch(c -> c.getName().toUpperCase().contains("XSRF"));
        assertThat(sonuc.getResponse().getHeaders("Set-Cookie"))
                .noneMatch(h -> h.toUpperCase().contains("XSRF"));
    }

    @Test
    void h2YoluCsrfMuafiyetiYokVeKorumaluDur() throws Exception {
        // H2 konsolu kapalı (test/prod) iken /h2/** için ne izin ne CSRF muafiyeti vardır.
        mvc.perform(post("/h2/login.do")).andExpect(status().isForbidden());
        mvc.perform(get("/h2/")).andExpect(status().is3xxRedirection());
    }
}
