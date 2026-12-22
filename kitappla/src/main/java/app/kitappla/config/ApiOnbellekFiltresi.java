package app.kitappla.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.ShallowEtagHeaderFilter;

import java.io.IOException;

/**
 * Mobil API'nin okuma yanıtlarını koşullu isteklere açar: yanıt gövdesinin özeti {@code ETag} olarak
 * gider, istemci aynı veriyi yeniden sorduğunda ({@code If-None-Match}) gövdesiz 304 alır.
 *
 * <p>Sunucunun darboğazı yükleme hattı olduğu için hedef gönderilen bayttır; sorgular yine çalışır,
 * bu yüzden istemci hiçbir zaman eski veri görmez.</p>
 *
 * <p>{@code private, no-cache}: yalnızca istemcinin kendi önbelleği saklar ve her kullanımdan önce sunucuya
 * sorar. Kimlik uçları ile yönetim uçları (öğrenci belgeleri dahil) kapsam dışıdır; onlarda
 * Spring Security'nin {@code no-store} başlığı geçerli kalır ve cihaz diskine hiçbir şey yazılmaz.</p>
 *
 * <p>Güvenlik zincirinden önce çalışır: başlık baştan konduğunda Spring Security kendi değerini yazmaz.</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 100)
public class ApiOnbellekFiltresi extends ShallowEtagHeaderFilter {

    static final String BASLIK = "private, no-cache";

    public ApiOnbellekFiltresi() {
        // Zayıf ETag: Caddy gövdeyi sıkıştırdığında bayt eşitliği iddiası geçersiz olurdu
        setWriteWeakETag(true);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!HttpMethod.GET.matches(request.getMethod())) return true;
        String yol = request.getRequestURI().substring(request.getContextPath().length());
        return !yol.startsWith("/api/v1/")
                || yol.startsWith("/api/v1/auth/")
                || yol.startsWith("/api/v1/admin/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setHeader(HttpHeaders.CACHE_CONTROL, BASLIK);
        super.doFilterInternal(request, response, chain);
    }
}
