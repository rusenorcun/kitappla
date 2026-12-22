package app.kitappla.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class TemizlikServiceTest {

    @Autowired TemizlikService temizlik;
    @Autowired JdbcTemplate jdbc;

    private void giris(String seri, int gunOnce) {
        jdbc.update("insert into persistent_logins(username, series, token, last_used) values ('t@test.local', ?, 'x', ?)",
                seri, Timestamp.from(Instant.now().minus(gunOnce, ChronoUnit.DAYS)));
    }

    private void jeton(String ozet, int bitisGunOnce) {
        jdbc.update("insert into auth_tokens(user_id, type, token_hash, expires_at, created_at) "
                        + "values ((select min(id) from users), 'PASSWORD_RESET', ?, ?, ?)", ozet,
                Timestamp.from(Instant.now().minus(bitisGunOnce, ChronoUnit.DAYS)),
                Timestamp.from(Instant.now().minus(bitisGunOnce + 1L, ChronoUnit.DAYS)));
    }

    @Test
    void yalnizcaGecersizKayitlarSilinir() {
        giris("temizlik-eski", 40);
        giris("temizlik-gecerli", 29);
        jeton("temizlik-eski", 40);
        jeton("temizlik-yeni", 2);

        temizlik.temizle();

        assertThat(jdbc.queryForList("select series from persistent_logins where series like 'temizlik-%'", String.class))
                .containsExactly("temizlik-gecerli");
        assertThat(jdbc.queryForList("select token_hash from auth_tokens where token_hash like 'temizlik-%'", String.class))
                .containsExactly("temizlik-yeni");
    }
}
