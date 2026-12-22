package app.kitappla.service;

import app.kitappla.domain.User;

/**
 * Üye askıya alındığında ya da hesabını sildiğinde karşı tarafa giden bildirimin tek kaynağı; tüm süreçlerde
 * aynı dili kullanır: "Karşı taraf askıya alındığı için buluşma iptal edildi ve hakkınız iade edildi."
 */
final class AskiBildirimi {

    static final String TUR = "askiya_alma";

    private AskiBildirimi() {
    }

    /**
     * @param ayrilan      askıya alınan ya da hesabını silen üye; cümledeki neden buna göre seçilir
     * @param kitap        kitabın adı
     * @param bulusmaVardi buluşma ayarlanmışsa "buluşma", değilse {@code surec} iptal edildi denir
     * @param surec        buluşma yoksa iptal edilen şey (talep, istek, takas teklifi…)
     * @param hakIade      karşı tarafa bir hak (kota, bağış adedi, ilan) geri verildiyse true
     * @param ek           hangi hakkın döndüğünü anlatan isteğe bağlı cümle
     */
    static String metin(User ayrilan, String kitap, boolean bulusmaVardi, String surec, boolean hakIade, String ek) {
        StringBuilder s = new StringBuilder("\"").append(kitap).append("\": Karşı taraf ")
                .append(ayrilan.isDeleted() ? "hesabını sildiği" : "askıya alındığı").append(" için ")
                .append(bulusmaVardi ? "buluşma" : surec).append(" iptal edildi");
        s.append(hakIade ? " ve hakkınız iade edildi." : ".");
        if (ek != null && !ek.isBlank()) s.append(' ').append(ek);
        return s.toString();
    }
}
