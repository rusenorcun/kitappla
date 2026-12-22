package app.kitappla.web;

import app.kitappla.domain.User;
import app.kitappla.repo.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {"kitappla.yasal.sorumlu=Örnek Sorumlu", "kitappla.yasal.surum=1.2"})
class PolitikaSayfalariTest {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;

    @ParameterizedTest
    @ValueSource(strings = {"/aydinlatma", "/kosullar", "/gizlilik", "/hesap-silme"})
    void girisYapmadanAcilirVeEksikBilgiTaslakUyarisiVerir(String yol) throws Exception {
        mvc.perform(get(yol)).andExpect(status().isOk())
                .andExpect(content().string(containsString("henüz taslaktır")))
                .andExpect(content().string(not(containsString("googleapis"))))
                .andExpect(content().string(containsString("/hesap-silme")));
    }

    @Test
    void doluBilgiGorunurEksikBilgiParantezleKalir() throws Exception {
        mvc.perform(get("/aydinlatma"))
                .andExpect(content().string(containsString("Örnek Sorumlu")))
                .andExpect(content().string(containsString("[ADRES]")))
                .andExpect(content().string(containsString("Sürüm: <span>1.2</span>")));
    }

    @Test
    void yaziTipiKendiSunucumuzdanGirissizGelir() throws Exception {
        mvc.perform(get("/fonts/plus-jakarta-sans.woff")).andExpect(status().isOk());
    }

    @Test
    void onaysizKayitOlmazOnayliKayitSurumuSaklar() throws Exception {
        var form = post("/register").with(csrf()).param("name", "Onay Testi")
                .param("email", "onay@test.local").param("password", "sifre12345");
        mvc.perform(form).andExpect(status().isOk()).andExpect(model().attribute("error", containsString("18 yaş")));
        assertThat(users.findByEmail("onay@test.local")).isEmpty();
        mvc.perform(post("/api/v1/auth/register").with(csrf()).contentType("application/json")
                        .content("{\"name\":\"Onay\",\"email\":\"onay@test.local\",\"password\":\"sifre12345\",\"acceptedTerms\":false}"))
                .andExpect(status().isBadRequest()).andExpect(content().string(containsString("18 yaş")));

        mvc.perform(form.param("acceptedTerms", "true")).andExpect(redirectedUrl("/login?kayit"));
        User u = users.findByEmail("onay@test.local").orElseThrow();
        assertThat(u.getTermsVersion()).isEqualTo("1.2");
        assertThat(u.getTermsAcceptedAt()).isNotNull();
    }
}
