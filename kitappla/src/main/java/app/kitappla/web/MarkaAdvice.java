package app.kitappla.web;

import app.kitappla.config.Marka;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Marka nesnesini TÜM şablon render'larına ekler: web sayfaları, hata sayfaları
 * ve Boot'un hata görünümü dâhil. Paket kısıtlaması yoktur; yalnızca ucuz bir
 * nesne referansı koyar, veritabanına dokunmaz.
 */
@ControllerAdvice
public class MarkaAdvice {

    private final Marka marka;
    private final app.kitappla.config.Yasal yasal;

    public MarkaAdvice(Marka marka, app.kitappla.config.Yasal yasal) {
        this.yasal = yasal;
        this.marka = marka;
    }

    @ModelAttribute("marka")
    public Marka marka() {
        return marka;
    }

    /** Politika sayfalarındaki kuruluma özgü bilgiler. */
    @ModelAttribute("yasal")
    public app.kitappla.config.Yasal yasal() {
        return yasal;
    }

    /** Sayfa yönetim alan adında mı sunuluyor? Menü buna göre üye bağlantılarını gizler. */
    @ModelAttribute("yonetimAlani")
    public boolean yonetimAlani(jakarta.servlet.http.HttpServletRequest request) {
        return Boolean.TRUE.equals(request.getAttribute(YonetimAlanAdiFiltresi.YONETIM_ALANI));
    }
}
