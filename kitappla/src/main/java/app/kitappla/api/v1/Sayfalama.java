package app.kitappla.api.v1;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/** API liste uçlarında isteğe bağlı sayfalama. */
final class Sayfalama {

    /** Sayfalı yanıtta toplam kayıt sayısını taşıyan başlık. */
    static final String TOPLAM_BASLIGI = "X-Total-Count";

    static final int EN_COK = 100;

    private Sayfalama() {
    }

    /**
     * {@code page} verilmezse ilk {@value #EN_COK} kayıt döner; toplam {@link #TOPLAM_BASLIGI} başlığındadır.
     * Bu uçlar herkese açık olduğundan tek istekle tüm katalog çekilemez. Sayfa boyutu 1–{@value #EN_COK} aralığında tutulur.
     */
    static Pageable of(Integer page, int size) {
        return page == null ? PageRequest.of(0, EN_COK) : PageRequest.of(Math.clamp(page, 0, 100_000), Math.clamp(size, 1, EN_COK));
    }
}
