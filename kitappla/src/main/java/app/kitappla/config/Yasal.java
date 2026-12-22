package app.kitappla.config;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Politika sayfalarında kuruluma göre değişen bilgiler (veri sorumlusu, sağlayıcılar, süreler).
 * <p>
 * Değerler ortam değişkenlerinden gelir. Eksik kalan bilgi sayfada köşeli parantezle görünür ve sayfanın
 * üstünde taslak uyarısı çıkar; uydurma bir değer gösterilmez. Uygulama eksikle de açılır, günlüğe uyarı yazar.
 */
@Component
public class Yasal {

    private static final Logger log = LoggerFactory.getLogger(Yasal.class);

    private final String surum;
    private final String aktarimDayanagi;
    private final Map<String, String> degerler = new LinkedHashMap<>();

    public Yasal(@Value("${kitappla.yasal.sorumlu:}") String sorumlu,
                 @Value("${kitappla.yasal.adres:}") String adres,
                 @Value("${kitappla.yasal.eposta-saglayici:}") String epostaSaglayici,
                 @Value("${kitappla.yasal.eposta-ulke:}") String epostaUlke,
                 @Value("${kitappla.yasal.sunucu-ulke:}") String sunucuUlke,
                 @Value("${kitappla.yasal.kayit-suresi:}") String kayitSuresi,
                 @Value("${kitappla.yasal.yururluk:}") String yururluk,
                 @Value("${kitappla.yasal.aktarim-dayanagi:}") String aktarimDayanagi,
                 @Value("${kitappla.yasal.surum:1.0}") String surum) {
        degerler.put("AD SOYAD / UNVAN", sorumlu.trim());
        degerler.put("ADRES", adres.trim());
        degerler.put("E-POSTA SAĞLAYICISI", epostaSaglayici.trim());
        degerler.put("E-POSTA SAĞLAYICISININ ÜLKESİ", epostaUlke.trim());
        degerler.put("SUNUCUNUN ÜLKESİ", sunucuUlke.trim());
        degerler.put("GÜVENLİK KAYDI SÜRESİ", kayitSuresi.trim());
        degerler.put("YÜRÜRLÜK TARİHİ", yururluk.trim());
        this.aktarimDayanagi = aktarimDayanagi.trim();
        this.surum = surum.isBlank() ? "1.0" : surum.trim();
        // users.terms_version sütunu 20 karakter: uzun sürüm bütün kayıtları hataya düşürürdü
        if (this.surum.length() > 20)
            throw new IllegalStateException("KITAPPLA_YASAL_SURUM en fazla 20 karakter olabilir.");
    }

    @PostConstruct
    void uyar() {
        if (isTaslak())
            log.warn("Politika sayfaları taslak: eksik bilgiler {}. KITAPPLA_YASAL_* değişkenlerini doldurun.", getEksikler());
    }

    public List<String> getEksikler() {
        return degerler.entrySet().stream().filter(e -> e.getValue().isEmpty()).map(Map.Entry::getKey).toList();
    }

    public boolean isTaslak() {
        return !getEksikler().isEmpty();
    }

    private String deger(String ad) {
        String v = degerler.get(ad);
        return v.isEmpty() ? "[" + ad + "]" : v;
    }

    /** Kayıtta kabul edilen kullanım koşullarının sürümü; metin değişince artırılır. */
    public String getSurum() { return surum; }
    public String getSorumlu() { return deger("AD SOYAD / UNVAN"); }
    public String getAdres() { return deger("ADRES"); }
    public String getEpostaSaglayici() { return deger("E-POSTA SAĞLAYICISI"); }
    public String getEpostaUlke() { return deger("E-POSTA SAĞLAYICISININ ÜLKESİ"); }
    public String getSunucuUlke() { return deger("SUNUCUNUN ÜLKESİ"); }
    public String getKayitSuresi() { return deger("GÜVENLİK KAYDI SÜRESİ"); }
    public String getYururluk() { return deger("YÜRÜRLÜK TARİHİ"); }

    /** Yurt dışına aktarımın hukuki dayanağını anlatan cümle; gerekmiyorsa boş. */
    public String getAktarimDayanagi() { return aktarimDayanagi; }
}
