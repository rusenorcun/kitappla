package app.kitappla.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.LogoutHandler;

import java.time.Duration;

/**
 * Çıkışta oturum ve "beni hatırla" çerezlerini, ayarlandıkları öznitelikle (HttpOnly, SameSite=Lax,
 * Secure) silen çıkış işleyicisi. Düz {@code deleteCookies} bu öznitelikleri göndermez; bazı tarayıcılar
 * öznitelikleri uyuşmayan silme başlığını yok sayabilir.
 */
public class OturumCerezleriniSil implements LogoutHandler {

    private final String[] cerezAdlari;
    private final boolean secureZorunlu;

    public OturumCerezleriniSil(boolean secureZorunlu, String... cerezAdlari) {
        this.secureZorunlu = secureZorunlu;
        this.cerezAdlari = cerezAdlari;
    }

    @Override
    public void logout(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        String ctx = request.getContextPath();
        String yol = (ctx == null || ctx.isEmpty()) ? "/" : ctx;
        boolean secure = secureZorunlu || request.isSecure();
        for (String ad : cerezAdlari) {
            ResponseCookie silici = ResponseCookie.from(ad, "")
                    .path(yol)
                    .maxAge(Duration.ZERO)
                    .httpOnly(true)
                    .secure(secure)
                    .sameSite("Lax")
                    .build();
            response.addHeader(HttpHeaders.SET_COOKIE, silici.toString());
        }
    }
}
