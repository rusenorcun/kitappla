package app.kitappla.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/** Kampüs ağından (eduroam) çıkan ortak adres kilitlenmez; hesap başına sınır orada da işler. */
@SpringBootTest(properties = "kitappla.login.ek-kampus-aglari=203.0.113.0/24")
@ActiveProfiles("test")
class KampusAgiTest {

    @Autowired LoginAttemptService attempts;

    private boolean kilitlenir(String ip) {
        for (int i = 0; i < attempts.maxAttemptsIp(); i++) attempts.recordFailure("k" + i + "@test.local", ip);
        return attempts.isIpBlocked(ip);
    }

    @Test
    void kampusAdresleriMuafDigerleriDegil() {
        assertThat(kilitlenir("144.122.71.5")).as("ODTÜ").isFalse();
        assertThat(kilitlenir("80.251.40.9")).as("Ankara Üniversitesi").isFalse();
        assertThat(kilitlenir("2001:a98:c000::1")).as("ULAKNET IPv6").isFalse();
        assertThat(kilitlenir("203.0.113.7")).as("elle eklenen ağ").isFalse();
        assertThat(kilitlenir("144.123.0.1")).as("kampüs dışı").isTrue();
        assertThat(kilitlenir("bilinmeyen")).as("IP olmayan değer").isTrue();
    }

    @Test
    void ayniHesabaDenemeKampusteDeKilitlenir() {
        for (int i = 0; i < attempts.maxAttempts(); i++) attempts.recordFailure("hedef@test.local", "144.122.71.6");
        assertThat(attempts.isBlocked("hedef@test.local", "144.122.71.6")).isTrue();
        assertThat(attempts.isBlocked("baska@test.local", "144.122.71.6")).isFalse();
    }
}
