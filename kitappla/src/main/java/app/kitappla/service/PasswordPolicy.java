package app.kitappla.service;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Parola politikası: web (kayıt, şifre sıfırlama, şifre değiştirme) ve /api/v1 uçlarının tamamı
 * bu tek doğrulayıcıyı kullanır. Kural: en az 8 karakter, en az bir harf ve bir rakam, en çok
 * 72 bayt (BCrypt sınırı; fazlası sessizce kırpılırdı), e-posta adresinin yerel kısmı olamaz.
 * Seed/demo hesaplar bu doğrulayıcıdan geçmez (doğrudan özetlenir).
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_BYTES = 72;

    private PasswordPolicy() {}

    /** Kural ihlalinde Türkçe mesajla {@link IllegalArgumentException} fırlatır; uygunsa sessizce döner. */
    public static void validate(String password) {
        validate(password, null);
    }

    public static void validate(String password, String email) {
        String hata = violation(password, email);
        if (hata != null) throw new IllegalArgumentException(hata);
    }

    /** İhlal varsa Türkçe mesajı, yoksa null döner. */
    public static String violation(String password, String email) {
        if (password == null || password.isBlank()) return "Şifre zorunludur.";
        if (password.codePointCount(0, password.length()) < MIN_LENGTH)
            return "Şifre en az " + MIN_LENGTH + " karakter olmalıdır.";
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES)
            return "Şifre en fazla " + MAX_BYTES + " bayt (yaklaşık 70 karakter) olabilir.";
        boolean harf = password.codePoints().anyMatch(Character::isLetter);
        boolean rakam = password.codePoints().anyMatch(Character::isDigit);
        if (!harf || !rakam) return "Şifre en az bir harf ve bir rakam içermelidir.";
        if (email != null && !email.isBlank()) {
            String local = email.trim().toLowerCase(Locale.ROOT);
            int at = local.indexOf('@');
            if (at > 0) local = local.substring(0, at);
            if (local.length() >= 4 && password.toLowerCase(Locale.ROOT).equals(local))
                return "Şifre e-posta adresinle aynı olamaz.";
        }
        return null;
    }
}
