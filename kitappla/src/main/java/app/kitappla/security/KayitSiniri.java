package app.kitappla.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bir IP adresinden saatte açılabilecek hesap sayısını sınırlar: her kayıt verilen adrese e-posta gönderir, sınırsız
 * kayıt siteyi spam aracına çevirir. Kampüs ağlarında çok sayıda öğrenci aynı adresten çıktığı için sınır yüksektir.
 */
@Component
public class KayitSiniri {

    public static final String MESAJ = "Bu bağlantıdan kısa sürede çok fazla hesap açıldı. Lütfen bir saat sonra tekrar dene.";
    private static final Logger log = LoggerFactory.getLogger(KayitSiniri.class);

    private final LoginAttemptService aglar;
    private final int saatlik;
    private final int kampusSaatlik;
    private final Cache<String, AtomicInteger> sayac = Caffeine.newBuilder()
            .maximumSize(50_000).expireAfterWrite(Duration.ofHours(1)).build();

    public KayitSiniri(LoginAttemptService aglar,
                       @Value("${kitappla.kayit.ip-saatlik:5}") int saatlik,
                       @Value("${kitappla.kayit.kampus-saatlik:200}") int kampusSaatlik) {
        this.aglar = aglar;
        this.saatlik = saatlik;
        this.kampusSaatlik = kampusSaatlik;
    }

    public boolean doldu(String ip) {
        AtomicInteger n = sayac.getIfPresent(String.valueOf(ip));
        boolean dolu = n != null && n.get() >= (aglar.kampusAgi(ip) ? kampusSaatlik : saatlik);
        if (dolu) log.warn("Kayıt sınırı doldu: ip={}", ip);
        return dolu;
    }

    /** Yalnızca açılan hesaplar sayılır; formu hatalı dolduran kişi kilitlenmez. */
    public void kaydet(String ip) {
        sayac.get(String.valueOf(ip), k -> new AtomicInteger()).incrementAndGet();
    }
}
