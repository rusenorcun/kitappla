package app.kitappla.service;

import java.util.Locale;

/** Liste aramalarında ortak yardımcı. */
final class Arama {

    private Arama() {
    }

    /**
     * Kitap adı ya da yazarında geçen metin için küçük harfli LIKE deseni.
     * Arama yoksa "%" döner (her şey eşleşir); kullanıcının yazdığı % ve _ harf olarak aranır.
     */
    static String desen(String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        String kacisli = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        // Java "İ"yi i + birleşen nokta (U+0307) yapar, PostgreSQL ise düz "i": aradaki fark yüzünden "İnce Memed"
        // hiçbir şey bulmuyordu. Joker iki biçimle de eşleşir ve dizini (pg_trgm) kullanılabilir bırakır.
        return "%" + kacisli.replace("i\u0307", "i%") + "%";
    }
}
