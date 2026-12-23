package app.kitappla.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.rememberme.CookieTheftException;
import org.springframework.security.web.authentication.rememberme.PersistentRememberMeToken;
import org.springframework.security.web.authentication.rememberme.PersistentTokenBasedRememberMeServices;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * OWASP ve RFC 6265bis standartlarına uygun kalıcı oturum (Remember-Me) servisi.
 * <p>
 * {@link PersistentTokenBasedRememberMeServices} üzerine:
 * <ul>
 *   <li>{@code SameSite=Lax} özniteliği,</li>
 *   <li>{@code HttpOnly=true} güvenliği,</li>
 *   <li>HTTPS/üretim durumunda {@code Secure=true} bayrağı,</li>
 *   <li>Oturumsuz (yalnızca çerezle) yapılan çıkışlarda da DB token temizliği,</li>
 *   <li>Aynı anda gelen isteklerin birbirini "çalıntı çerez" saydırmaması için kısa hoşgörü süresi</li>
 * </ul>
 * ekleyerek çerez kopyalama ve CSRF risklerini asgariye indirir.
 */
public class KitapplaRememberMeServices extends PersistentTokenBasedRememberMeServices {

    public static final String REMEMBER_ME_COOKIE_NAME = "kitappla-remember-me";
    public static final String REMEMBER_ME_PARAM = "remember-me";

    private final PersistentTokenRepository tokenRepository;
    private Boolean secureCookie;

    /**
     * Jeton her otomatik girişte değişir. Sunucu yeniden başladığında uygulama birkaç isteği birlikte gönderir;
     * hepsi eski jetonu taşır ve ilki dışındakiler hırsızlık sayılıp üyenin bütün kalıcı oturumlarını sildirirdi.
     * Az önce değiştirilen jeton bu süre boyunca kabul edilir.
     */
    private static final Duration HOSGORU = Duration.ofSeconds(60);

    private record OncekiJeton(String deger, Instant sonGecerlilik) { }

    /** Seri numarası → az önce değiştirilen jeton. */
    private final Map<String, OncekiJeton> oncekiler = new ConcurrentHashMap<>();

    public KitapplaRememberMeServices(String key, UserDetailsService userDetailsService, PersistentTokenRepository tokenRepository) {
        super(key, userDetailsService, tokenRepository);
        this.tokenRepository = tokenRepository;
        setParameter(REMEMBER_ME_PARAM);
        setCookieName(REMEMBER_ME_COOKIE_NAME);
    }

    @Override
    public void setUseSecureCookie(boolean useSecureCookie) {
        super.setUseSecureCookie(useSecureCookie);
        this.secureCookie = useSecureCookie;
    }

    /** API girişi: mobil uygulamada "beni hatırla" kutusu yoktur, oturum her zaman kalıcıdır. */
    public void hatirla(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        onLoginSuccess(request, response, authentication);
    }

    /** Çalıntı sayılan çerez 500 değil, "giriş yapılmamış" demektir; çerez ve kayıtlar üst sınıfta silinmiştir. */
    @Override
    public Authentication autoLogin(HttpServletRequest request, HttpServletResponse response) {
        try {
            return super.autoLogin(request, response);
        } catch (CookieTheftException ex) {
            logger.warn("Kalıcı oturum çerezi eski bir jeton taşıyor; üyenin kalıcı oturumları kapatıldı.");
            return null;
        }
    }

    @Override
    protected synchronized UserDetails processAutoLoginCookie(String[] tokens, HttpServletRequest request,
                                                              HttpServletResponse response) {
        Instant simdi = Instant.now();
        oncekiler.values().removeIf(o -> o.sonGecerlilik().isBefore(simdi));
        if (tokens.length == 2) {
            OncekiJeton onceki = oncekiler.get(tokens[0]);
            PersistentRememberMeToken guncel = onceki != null && onceki.deger().equals(tokens[1])
                    ? tokenRepository.getTokenForSeries(tokens[0]) : null;
            if (guncel != null) {
                setCookie(new String[]{guncel.getSeries(), guncel.getTokenValue()}, getTokenValiditySeconds(), request, response);
                return getUserDetailsService().loadUserByUsername(guncel.getUsername());
            }
        }
        UserDetails uye = super.processAutoLoginCookie(tokens, request, response);
        oncekiler.put(tokens[0], new OncekiJeton(tokens[1], simdi.plus(HOSGORU)));
        return uye;
    }

    @Override
    protected void setCookie(String[] tokens, int maxAge, HttpServletRequest request, HttpServletResponse response) {
        String cookieValue = encodeCookie(tokens);
        Cookie cookie = new Cookie(getCookieName(), cookieValue);
        cookie.setPath(getCookiePath(request));
        cookie.setMaxAge(maxAge);
        cookie.setHttpOnly(true);
        boolean secure = (secureCookie != null) ? secureCookie : request.isSecure();
        if (secure) {
            cookie.setSecure(true);
        }
        cookie.setAttribute("SameSite", "Lax");
        response.addCookie(cookie);
    }

    @Override
    protected void cancelCookie(HttpServletRequest request, HttpServletResponse response) {
        Cookie cookie = new Cookie(getCookieName(), null);
        cookie.setMaxAge(0);
        cookie.setPath(getCookiePath(request));
        cookie.setHttpOnly(true);
        boolean secure = (secureCookie != null) ? secureCookie : request.isSecure();
        if (secure) {
            cookie.setSecure(true);
        }
        cookie.setAttribute("SameSite", "Lax");
        response.addCookie(cookie);
    }

    @Override
    public void logout(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        super.logout(request, response, authentication);
        if (authentication == null && tokenRepository != null) {
            String rememberMeCookie = extractRememberMeCookie(request);
            if (rememberMeCookie != null && !rememberMeCookie.isBlank()) {
                try {
                    String[] cookieTokens = decodeCookie(rememberMeCookie);
                    if (cookieTokens.length == 2) {
                        String series = cookieTokens[0];
                        PersistentRememberMeToken token = tokenRepository.getTokenForSeries(series);
                        if (token != null) {
                            tokenRepository.removeUserTokens(token.getUsername());
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }
    }

    private String getCookiePath(HttpServletRequest request) {
        String contextPath = request.getContextPath();
        return (contextPath != null && !contextPath.isEmpty()) ? contextPath : "/";
    }
}
