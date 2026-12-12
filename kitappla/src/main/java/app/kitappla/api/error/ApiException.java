package app.kitappla.api.error;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

import java.util.Map;

/**
 * Durum kodu ve makinece okunur hata kodu açıkça belli olan API hatası. Metin eşlemesine dayanan
 * {@code IllegalStateException}/{@code IllegalArgumentException} yerine, istemcinin ayırt etmesi gereken
 * durumlar (yanlış kimlik bilgisi 401, askıya alınmış hesap 403, kilit 429, çakışma 409…) için kullanılır.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final transient HttpHeaders headers = new HttpHeaders();
    private final Map<String, String> details;

    public ApiException(HttpStatus status, String code, String message) {
        this(status, code, message, null);
    }

    public ApiException(HttpStatus status, String code, String message, Map<String, String> details) {
        super(message);
        this.status = status;
        this.code = code;
        this.details = details;
    }

    public ApiException withHeader(String name, String value) {
        headers.add(name, value);
        return this;
    }

    public HttpStatus status() { return status; }
    public String code() { return code; }
    public HttpHeaders headers() { return headers; }
    public Map<String, String> details() { return details; }

    /** Bilinmeyen enum değeri: sessizce varsayılana düşmek yerine alan bazlı 400. */
    public static <E extends Enum<E>> E enumValue(Class<E> type, String raw, String field, E whenBlank) {
        if (raw == null || raw.isBlank()) return whenBlank;
        try {
            return Enum.valueOf(type, raw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            String msg = "Geçersiz değer: " + field + ".";
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", msg, Map.of(field, msg));
        }
    }
}
