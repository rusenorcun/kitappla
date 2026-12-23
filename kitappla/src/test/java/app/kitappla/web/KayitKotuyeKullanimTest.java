package app.kitappla.web;

import app.kitappla.repo.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Kayıt formu, başkalarına spam e-postası göndertmek için kullanılamaz. */
@SpringBootTest(properties = {"kitappla.kayit.ip-saatlik=2", "kitappla.kayit.kampus-saatlik=3",
        "kitappla.login.kampus-aglari=10.9.0.0/16"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class KayitKotuyeKullanimTest {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;

    private static String eposta() { return "k-" + UUID.randomUUID() + "@test.local"; }

    private ResultActions web(String ad, String eposta, String ip, String tuzak) throws Exception {
        return mvc.perform(post("/register").with(csrf()).with(r -> { r.setRemoteAddr(ip); return r; })
                .param("name", ad).param("email", eposta).param("password", "sifre12345")
                .param("acceptedTerms", "true").param("webSitesi", tuzak));
    }

    @Test
    void reklamMetniAdOlarakKabulEdilmez() throws Exception {
        for (String ad : new String[]{"* * * Heads up! $3000 bonus", "Join https://ornek.site/a.php", "Bonus ornek.site",
                "www.ornek.com", "Kazan 777", "A", "Ab ".repeat(40)}) {
            String e = eposta();
            web(ad, e, "203.0.113.1", "").andExpect(view().name("register"))
                    .andExpect(content().string(containsString("yalnızca harflerle")));
            assertThat(users.existsByEmail(e)).as(ad).isFalse();
        }
    }

    @Test
    void gercekAdlarKabulEdilir() throws Exception {
        int i = 10;
        for (String ad : new String[]{"Ayşe Gül Öztürk", "M. Can Işık", "M.Can Işık", "Jean-Luc O'Neil", "محمد علي", "Çağrı"})
            web(ad, eposta(), "203.0.113." + i++, "").andExpect(redirectedUrl("/login?kayit"));
    }

    @Test
    void ayniIpdenSaatlikSinirAsilamaz() throws Exception {
        String ip = "203.0.113.50";
        web("Bir Kişi", eposta(), ip, "").andExpect(redirectedUrl("/login?kayit"));
        web("İki Kişi", eposta(), ip, "").andExpect(redirectedUrl("/login?kayit"));
        web("Üç Kişi", eposta(), ip, "").andExpect(content().string(containsString("çok fazla hesap")));
        mvc.perform(post("/api/v1/auth/register").with(csrf()).with(r -> { r.setRemoteAddr(ip); return r; })
                        .contentType("application/json").content("{\"name\":\"Mobil Kişi\",\"email\":\"" + eposta()
                                + "\",\"password\":\"sifre12345\",\"acceptedTerms\":true}"))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("TOO_MANY_ATTEMPTS"));
        // Kampüs ağının sınırı ayrı ve yüksek
        for (int i = 0; i < 3; i++) web("Kampüs Üyesi", eposta(), "10.9.1.1", "").andExpect(redirectedUrl("/login?kayit"));
    }

    @Test
    void tuzakAlaniDolduranBotaHesapAcilmaz() throws Exception {
        String e = eposta();
        web("Bot Kişi", e, "203.0.113.60", "http://x").andExpect(redirectedUrl("/login?kayit"));
        assertThat(users.existsByEmail(e)).isFalse();
    }
}
