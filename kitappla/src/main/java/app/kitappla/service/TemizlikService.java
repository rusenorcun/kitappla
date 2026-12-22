package app.kitappla.service;

import app.kitappla.repo.AuthTokenRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

/** Artık hiçbir işe yaramayan güvenlik kayıtlarını her gece siler; aksi hâlde bu tablolar sınırsız büyür. */
@Service
public class TemizlikService {

    private static final Duration JETON_PAYI = Duration.ofDays(30);

    private final AuthTokenRepository tokens;
    private final JdbcTemplate jdbc;
    private final int hatirlaGun;

    public TemizlikService(AuthTokenRepository tokens, JdbcTemplate jdbc,
                           @Value("${kitappla.security.remember-me.validity-days:30}") int hatirlaGun) {
        this.tokens = tokens;
        this.jdbc = jdbc;
        this.hatirlaGun = hatirlaGun;
    }

    @Scheduled(cron = "0 20 4 * * *")
    @Transactional
    public void temizle() {
        Instant simdi = Instant.now();
        tokens.suresiGecenleriSil(simdi.minus(JETON_PAYI));
        // Çerezin geçerliliği last_used'dan başlar: bu süreden eski kayıtla zaten giriş yapılamaz (bir gün pay)
        jdbc.update("delete from persistent_logins where last_used < ?",
                Timestamp.from(simdi.minus(Duration.ofDays(hatirlaGun + 1L))));
    }
}
