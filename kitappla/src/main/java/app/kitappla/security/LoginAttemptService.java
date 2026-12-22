package app.kitappla.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Başarısız giriş denemelerini kayan pencerede sayar; kaba kuvvet denemelerini ve password spraying saldırılarını engeller.
 * Bellek içi boyut ve süre sınırlı Caffeine önbelleğinde tutulur.
 */
@Service
public class LoginAttemptService {

    private static final Logger log = LoggerFactory.getLogger(LoginAttemptService.class);
    /** Bu sayıdan itibaren (ve eşik dolduğunda) tekrarlanan başarısız girişler WARN olarak günlüğe yazılır. */
    private static final int UYARI_ESIGI = 3;

    private final int maxAttempts;
    private final int maxAttemptsIp;
    private final Duration window;
    private final Cache<String, Deque<Instant>> failures;
    private final List<IpAddressMatcher> kampusAglari;

    public LoginAttemptService(@Value("${kitappla.login.max-attempts:8}") int maxAttempts,
                               @Value("${kitappla.login.max-attempts-ip:40}") int maxAttemptsIp,
                               @Value("${kitappla.login.window-minutes:15}") int windowMinutes,
                               @Value("${kitappla.login.kampus-aglari:},${kitappla.login.ek-kampus-aglari:}")
                               List<String> kampusAglari) {
        this.kampusAglari = kampusAglari.stream().map(String::trim).filter(a -> !a.isEmpty())
                .map(IpAddressMatcher::new).toList();
        this.maxAttempts = maxAttempts;
        this.maxAttemptsIp = maxAttemptsIp;
        this.window = Duration.ofMinutes(windowMinutes);
        this.failures = Caffeine.newBuilder()
                .maximumSize(20_000)
                .expireAfterAccess(this.window.plusMinutes(5))
                .build();
    }

    /** Aynı e-posta + IP çifti anahtarı. */
    public static String key(String email, String ip) {
        return (email == null ? "?" : email.trim().toLowerCase(Locale.ROOT)) + "|" + (ip == null ? "?" : ip.trim());
    }

    /** Yalnız-IP anahtarı (password spraying tespiti için). */
    public static String ipKey(String ip) {
        return "ip:" + (ip == null ? "?" : ip.trim());
    }

    /** E-posta + IP veya yalnız-IP sınırının aşılıp aşılmadığını denetler. */
    public boolean isBlocked(String email, String ip) {
        return isBlocked(key(email, ip)) || isIpBlocked(ip);
    }

    /** Belirli bir anahtarın (e-posta|IP) kilitli olup olmadığını denetler. */
    public boolean isBlocked(String key) {
        return isKeyBlocked(key, maxAttempts);
    }

    /**
     * Belirli bir IP'nin küresel kilitli olup olmadığını denetler. Kampüs ağları muaftır: eduroam'da çok sayıda
     * öğrenci aynı adresten çıkar, birkaçının yanlış şifresi hepsini kilitlerdi. Hesap başına sınır orada da geçerlidir.
     */
    public boolean isIpBlocked(String ip) {
        return !kampusAgi(ip) && isKeyBlocked(ipKey(ip), maxAttemptsIp);
    }

    private boolean kampusAgi(String ip) {
        if (ip == null) return false;
        try {
            return kampusAglari.stream().anyMatch(ag -> ag.matches(ip));
        } catch (IllegalArgumentException ex) {
            return false;   // IP biçiminde olmayan değer
        }
    }

    /** Başarısız denemeyi hem e-posta+IP hem de yalnız-IP sayacına kaydeder. */
    public void recordFailure(String email, String ip) {
        int emailSayisi = recordFailureForKey(key(email, ip));
        int ipSayisi = recordFailureForKey(ipKey(ip));
        if (emailSayisi >= UYARI_ESIGI || ipSayisi >= UYARI_ESIGI) {
            log.warn("Tekrarlanan başarısız giriş: hesap={} ip={} hesapDeneme={}/{} ipDeneme={}/{}{}",
                    maskEmail(email), ip, emailSayisi, maxAttempts, ipSayisi, maxAttemptsIp,
                    (emailSayisi >= maxAttempts || isIpBlocked(ip)) ? " KİLİTLENDİ" : "");
        } else {
            log.info("Başarısız giriş: hesap={} ip={}", maskEmail(email), ip);
        }
    }

    /** Günlük için e-postayı maskeler: "ayse.yilmaz@okul.edu.tr" -> "ay***@o***.tr". Düz e-posta asla yazılmaz. */
    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) return "?";
        String e = email.trim().replaceAll("\\p{Cntrl}", "");
        int at = e.indexOf("@");
        if (at <= 0) return e.substring(0, Math.min(1, e.length())) + "***";
        String yerel = e.substring(0, at);
        String alan = e.substring(at + 1);
        int nokta = alan.lastIndexOf(".");
        String uzanti = nokta >= 0 ? alan.substring(nokta) : "";
        return yerel.substring(0, Math.min(2, yerel.length())) + "***@"
                + alan.substring(0, Math.min(1, alan.length())) + "***" + uzanti;
    }

    /** Başarısız denemeyi tekil anahtara kaydeder (thread-safe). */
    public void recordFailure(String key) {
        recordFailureForKey(key);
    }

    /** Başarılı girişte e-posta+IP sayacı sıfırlanır. */
    public void reset(String email, String ip) {
        reset(key(email, ip));
    }

    /** Belirli bir anahtarı sıfırlar. */
    public void reset(String key) {
        if (key != null) {
            failures.invalidate(key);
        }
    }

    /** IP sayacını sıfırlar. */
    public void resetIp(String ip) {
        if (ip != null) {
            failures.invalidate(ipKey(ip));
        }
    }

    public int windowMinutes() {
        return (int) window.toMinutes();
    }

    public int maxAttempts() {
        return maxAttempts;
    }

    public int maxAttemptsIp() {
        return maxAttemptsIp;
    }

    /** Önbellekte takip edilen başarısız giriş deneme anahtarı sayısı. */
    public long trackedFailureCount() {
        return failures.estimatedSize();
    }

    private boolean isKeyBlocked(String k, int max) {
        if (k == null) return false;
        Deque<Instant> hits = failures.getIfPresent(k);
        if (hits == null || hits.isEmpty()) return false;
        synchronized (hits) {
            Instant limit = Instant.now().minus(window);
            while (!hits.isEmpty() && hits.peekFirst().isBefore(limit)) {
                hits.pollFirst();
            }
            if (hits.isEmpty()) {
                failures.invalidate(k);
                return false;
            }
            return hits.size() >= max;
        }
    }

    private int recordFailureForKey(String k) {
        if (k == null) return 0;
        int[] sayi = new int[1];
        failures.asMap().compute(k, (key, hits) -> {
            if (hits == null) {
                hits = new ArrayDeque<>();
            }
            synchronized (hits) {
                Instant limit = Instant.now().minus(window);
                while (!hits.isEmpty() && hits.peekFirst().isBefore(limit)) {
                    hits.pollFirst();
                }
                hits.addLast(Instant.now());
            }
            sayi[0] = hits.size();
            return hits;
        });
        return sayi[0];
    }
}
