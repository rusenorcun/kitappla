package app.kitappla.web;

import org.springframework.data.domain.PageRequest;

/** HTML liste sayfalarında (keşfet, takas, istekler) bir seferde gösterilen kayıt sayısı. */
final class ListeSayfasi {

    static final int BOYUT = 24;

    /** Adres çubuğundan gelen dev sayfa numarası veritabanında taşma hatası (500) vermesin. */
    static final int EN_COK_SAYFA = 100_000;

    private ListeSayfasi() {
    }

    static PageRequest of(int sayfa) {
        return PageRequest.of(Math.clamp(sayfa, 0, EN_COK_SAYFA), BOYUT);
    }
}
