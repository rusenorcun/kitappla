package app.kitappla.config;

import java.util.Set;

/**
 * "Beni hatırla" imza anahtarının doğrulaması. Geliştirmede varsayılan anahtara düşülür ve uyarılır;
 * üretimde (prod profili) boş, bilinen varsayılan ya da kısa anahtarla uygulama AÇILMAZ.
 */
final class RememberMeAnahtari {

    static final String VARSAYILAN = "kitappla-super-secret-remember-me-key-change-in-prod";
    static final int EN_AZ_UZUNLUK = 32;

    private static final Set<String> BILINEN_ZAYIFLAR = Set.of(
            VARSAYILAN, "kitappla-prod-secret-remember-me-key");

    private RememberMeAnahtari() {}

    static boolean zayifMi(String anahtar) {
        return anahtar == null || anahtar.isBlank()
                || BILINEN_ZAYIFLAR.contains(anahtar) || anahtar.length() < EN_AZ_UZUNLUK;
    }

    /** Kullanılacak anahtarı döndürür; üretimde zayıfsa {@link IllegalStateException} fırlatır. */
    static String coz(String yapilandirilan, boolean uretim, org.slf4j.Logger log) {
        if (uretim && zayifMi(yapilandirilan)) {
            throw new IllegalStateException("KITAPPLA_REMEMBER_ME_KEY üretimde zorunludur ve en az "
                    + EN_AZ_UZUNLUK + " karakterlik, varsayılan olmayan bir değer olmalıdır "
                    + "(örn: openssl rand -base64 32).");
        }
        String anahtar = (yapilandirilan == null || yapilandirilan.isBlank()) ? VARSAYILAN : yapilandirilan;
        if (zayifMi(anahtar)) {
            log.warn("\"Beni hatırla\" anahtarı varsayılan/zayıf değerde. KITAPPLA_REMEMBER_ME_KEY ortam "
                    + "değişkenine uzun, rastgele bir değer verin (üretimde bu zorunludur).");
        }
        return anahtar;
    }
}
