package app.kitappla.web;

import app.kitappla.security.AppUserDetails;
import app.kitappla.domain.User;
import app.kitappla.repo.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockAsyncContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import java.io.IOException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** İstemci kopuşları yutulur, gerçek G/Ç hataları yukarı iletilir. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class KopanBaglantiTest {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;

    private static IOException turkceKopus() {
        IOException kopus = new IOException("Kurulan bir bağlantı, ana makinenizdeki yazılım tarafından iptal edildi");
        kopus.setStackTrace(new StackTraceElement[]{
                new StackTraceElement("sun.nio.ch.SocketDispatcher", "write0", "SocketDispatcher.java", -2),
                new StackTraceElement("org.apache.tomcat.util.net.NioEndpoint$NioSocketWrapper", "doWrite", "NioEndpoint.java", 1436)});
        return kopus;
    }

    @Test
    void kopusGercekHatadanAyrilir() {
        assertThat(KopanBaglanti.mi(new IOException("Broken pipe"))).isTrue();
        assertThat(KopanBaglanti.mi(new IOException("Connection reset by peer"))).isTrue();
        assertThat(KopanBaglanti.mi(turkceKopus())).isTrue();
        assertThat(KopanBaglanti.mi(new IOException("Aygıtta yer kalmadı"))).isFalse();
    }

    /** Akış koptuğunda hata Tomcat'e kadar çıkmaz; çıkarsa her kopuş ERROR olarak günlüğe yazılır. */
    @Test
    void canliAkisKopuncaHataTomcateUlasmaz() throws Exception {
        akisiKopar(new IOException("Broken pipe"));
        akisiKopar(turkceKopus());
    }

    private void akisiKopar(IOException kopus) throws Exception {
        User u = new User();
        u.setName("Akış");
        u.setEmail("akis-" + UUID.randomUUID() + "@test.local");
        u.setPasswordHash("x");
        u = users.save(u);
        MvcResult akis = mvc.perform(get("/bildirimler/akis").with(user(new AppUserDetails(u)))).andReturn();

        MockAsyncContext baglam = (MockAsyncContext) akis.getRequest().getAsyncContext();
        for (AsyncListener dinleyici : baglam.getListeners()) dinleyici.onError(new AsyncEvent(baglam, kopus));

        assertThatCode(() -> mvc.perform(asyncDispatch(akis))).doesNotThrowAnyException();
    }
}
