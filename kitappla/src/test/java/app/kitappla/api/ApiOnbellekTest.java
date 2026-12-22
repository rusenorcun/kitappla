package app.kitappla.api;

import app.kitappla.domain.User;
import app.kitappla.repo.UserRepository;
import app.kitappla.security.AppUserDetails;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Mobil API okuma yanıtları koşullu istekle yeniden doğrulanır; hassas uçlar hiç saklanmaz. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiOnbellekTest {

    private static final String LISTE = "/api/v1/donations?page=0&size=24";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;

    @Test
    void degismeyenListeGovdesiz304Doner() throws Exception {
        String etag = mvc.perform(get(LISTE))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-cache"))
                .andReturn().getResponse().getHeader("ETag");
        assertThat(etag).startsWith("W/");

        byte[] govde = mvc.perform(get(LISTE).header("If-None-Match", etag))
                .andExpect(status().isNotModified())
                .andExpect(header().exists("X-Total-Count"))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(govde).isEmpty();
    }

    @Test
    void kimlikVeYonetimUclariSaklanmaz() throws Exception {
        mvc.perform(get("/api/v1/auth/csrf"))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(header().doesNotExist("ETag"));

        User admin = users.findAll().stream().filter(User::isAdmin).findFirst().orElseThrow();
        mvc.perform(get("/api/v1/admin/stats").with(user(new AppUserDetails(admin))))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(header().doesNotExist("ETag"));
    }

    @Test
    void hataYanitiEtagTasimaz() throws Exception {
        mvc.perform(get("/api/v1/notifications"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("ETag"));
    }
}
