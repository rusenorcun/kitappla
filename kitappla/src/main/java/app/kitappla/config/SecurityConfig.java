package app.kitappla.config;

import app.kitappla.repo.UserRepository;
import app.kitappla.security.EpostaDogrulamaFiltresi;
import app.kitappla.security.FreshPrincipalFilter;
import app.kitappla.security.LoginAttemptHandlers;
import app.kitappla.security.LoginAttemptService;
import app.kitappla.security.LoginRateLimitFilter;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.session.HttpSessionEventPublisher;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;

import app.kitappla.security.AppUserDetailsService;
import app.kitappla.security.KitapplaRememberMeServices;
import org.springframework.security.web.authentication.rememberme.JdbcTokenRepositoryImpl;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;
import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;

@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SessionRegistry sessionRegistry() {
        return new SessionRegistryImpl();
    }

    @Bean
    public HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }

    @Value("${spring.h2.console.enabled:false}")
    private boolean h2ConsoleEnabled;

    @Value("${kitappla.security.remember-me.key:}")
    private String rememberMeKey;

    @Value("${kitappla.security.max-sessions:3}")
    private int maxSessions;

    @Value("${server.servlet.session.cookie.secure:false}")
    private boolean oturumCerezSecure;

    @Value("${server.servlet.session.cookie.name:KITAPPLA_SESSION}")
    private String oturumCerezAdi;

    private final org.springframework.core.env.Environment env;

    public SecurityConfig(org.springframework.core.env.Environment env) {
        this.env = env;
    }

    @Value("${kitappla.security.remember-me.validity-days:30}")
    private int rememberMeValidityDays;

    @Value("${kitappla.security.remember-me.secure:false}")
    private boolean rememberMeSecure;

    @Bean
    public PersistentTokenRepository persistentTokenRepository(DataSource dataSource) {
        JdbcTokenRepositoryImpl repo = new JdbcTokenRepositoryImpl();
        repo.setDataSource(dataSource);
        try (var conn = dataSource.getConnection();
             var stmt = conn.createStatement()) {
            stmt.execute("CREATE TABLE IF NOT EXISTS persistent_logins (" +
                    "username VARCHAR(100) NOT NULL, " +
                    "series VARCHAR(64) PRIMARY KEY, " +
                    "token VARCHAR(64) NOT NULL, " +
                    "last_used TIMESTAMP NOT NULL)");
        } catch (Exception ignored) {
            // Şema Flyway tarafından yönetiliyorsa veya tablo zaten varsa yok sayılır
        }
        return repo;
    }

    @Bean
    public KitapplaRememberMeServices rememberMeServices(AppUserDetailsService userDetailsService,
                                                         PersistentTokenRepository tokenRepository) {
        // Boş KITAPPLA_REMEMBER_ME_KEY= satırı geliştirmede varsayılana düşer (uyarıyla); üretimde
        // (prod profili) zayıf/boş/kısa anahtarla uygulama açılmaz.
        String anahtar = RememberMeAnahtari.coz(rememberMeKey,
                env.acceptsProfiles(org.springframework.core.env.Profiles.of("prod")),
                org.slf4j.LoggerFactory.getLogger(SecurityConfig.class));
        KitapplaRememberMeServices services = new KitapplaRememberMeServices(
                anahtar, userDetailsService, tokenRepository);
        services.setTokenValiditySeconds(rememberMeValidityDays * 24 * 60 * 60);
        services.setUseSecureCookie(rememberMeSecure);
        return services;
    }

    @Bean
    public CsrfTokenRepository apiCsrfTokenRepository() {
        return new HttpSessionCsrfTokenRepository();
    }

    @Bean
    @Order(1)
    public SecurityFilterChain apiFilterChain(HttpSecurity http, UserRepository users,
                                             SessionRegistry sessionRegistry,
                                             CsrfTokenRepository apiCsrfTokenRepository,
                                             KitapplaRememberMeServices rememberMeServices) throws Exception {
        http
            .securityMatcher("/api/v1/**")
            .csrf(csrf -> csrf.csrfTokenRepository(apiCsrfTokenRepository))
            // API'de "girişten sonra geri dön" yoktur; açık kalırsa kimliksiz her istek (botlar) 14 gün yaşayan
            // bir oturum açıp sunucu belleğinde birikir.
            .requestCache(cache -> cache.disable())
            .sessionManagement(session -> session
                // Mobil + web (+ ikinci cihaz) birlikte kullanımı bozulmasın diye 1 değil 3; yine de sınırsız
                // oturum çalıntı kimlik bilgisiyle sessizce çoğalmasın. Aşan yeni girişte EN ESKİ oturum
                // düşer (maxSessionsPreventsLogin=false: kullanıcı kilitlenmez).
                .maximumSessions(maxSessions)
                .sessionRegistry(sessionRegistry)
                // Yönetici izleçten sonlandırdığında: yönlendirme ya da düz metin değil, uygulamanın anlayacağı
                // 401 JSON (uygulama 401'de oturumu kapatır).
                .expiredSessionStrategy(event -> {
                    var res = event.getResponse();
                    res.setStatus(HttpStatus.UNAUTHORIZED.value());
                    res.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    res.setCharacterEncoding(StandardCharsets.UTF_8.name());
                    res.getWriter().write(
                            "{\"error\":\"Oturumun sonlandırıldı. Lütfen tekrar giriş yap.\",\"message\":\"Oturumun sonlandırıldı. Lütfen tekrar giriş yap.\",\"code\":\"SESSION_EXPIRED\"}");
                })
            )
            // Oturumlar bellektedir; kalıcı çerez olmasa her sunucu güncellemesi bütün mobil üyeleri çıkarırdı.
            .rememberMe(remember -> remember.rememberMeServices(rememberMeServices))
            .addFilterBefore(new FreshPrincipalFilter(users), AuthorizationFilter.class)
            // Tazelenmiş kullanıcıya göre karar verir; bu yüzden ondan sonra eklenir (aynı sıradaki
            // filtreler ekleniş sırasını korur).
            .addFilterBefore(new EpostaDogrulamaFiltresi(), AuthorizationFilter.class)
            .exceptionHandling(e -> e
                .authenticationEntryPoint((request, response, authException) -> {
                    response.setStatus(HttpStatus.UNAUTHORIZED.value());
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                    response.getWriter().write("{\"error\":\"Kimlik doğrulama başarısız.\",\"message\":\"Kimlik doğrulama başarısız.\",\"code\":\"UNAUTHORIZED\"}");
                })
                .accessDeniedHandler((request, response, accessDeniedException) -> {
                    response.setStatus(HttpStatus.FORBIDDEN.value());
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                    // CSRF reddi, yetki reddinden ayrı kodla döner: istemci yalnızca bu durumda jeton yenileyip
                    // isteği bir kez daha gönderir; iş kuralı kaynaklı 403'ler asla yeniden denenmez.
                    boolean csrf = accessDeniedException instanceof org.springframework.security.web.csrf.CsrfException;
                    String mesaj = csrf ? "Oturum doğrulaması yenilenmeli. Lütfen tekrar deneyin." : "Bu işlem için yetkiniz bulunmuyor.";
                    String kod = csrf ? "CSRF_INVALID" : "FORBIDDEN";
                    response.getWriter().write("{\"error\":\"" + mesaj + "\",\"message\":\"" + mesaj + "\",\"code\":\"" + kod + "\"}");
                })
            )
            .authorizeHttpRequests(auth -> auth
                .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()   // bkz. webFilterChain
                .requestMatchers(HttpMethod.GET,
                        "/api/v1/features",
                        "/api/v1/pickup-points",
                        "/api/v1/donations",
                        "/api/v1/donations/**",
                        "/api/v1/requests/open",
                        "/api/v1/swap/discover",
                        "/api/v1/books/**").permitAll()
                .requestMatchers("/api/v1/auth/**").permitAll()
                // POST /api/v1/books/preview sunucuya dış adres indirttirir (OpenGraph).
                // SSRF doğrulayıcısı hedefi sınırlar ama kimliksiz bırakılırsa uç,
                // herkese açık bir "sunucudan getir" servisi olur. Giriş şartı aranır;
                // istemcide de yalnızca bağış oluştururken (oturum açıkken) çağrılıyor.
                .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                .anyRequest().authenticated()
            );

        return http.build();
    }

    /**
     * Web (Thymeleaf/HTML) arayüzü için güvenlik zinciri.
     */
    @Bean
    @Order(2)
    public SecurityFilterChain webFilterChain(HttpSecurity http, UserRepository users,
                                           LoginAttemptService attempts,
                                           SessionRegistry sessionRegistry,
                                           KitapplaRememberMeServices rememberMeServices) throws Exception {
        var sayfaIstekleri = LoginAttemptHandlers.sayfaIstekleri();
        http
            .requestCache(cache -> cache.requestCache(sayfaIstekleri))
            .sessionManagement(session -> session
                .maximumSessions(maxSessions)
                .sessionRegistry(sessionRegistry)
                .expiredUrl("/login?oturum-doldu")
            )
            // Yetki kararı verilmeden önce kullanıcıyı tazele: yönetici işlemleri
            // (onay, yetki, askı) yeniden giriş beklemeden geçerli olsun.
            .addFilterBefore(new FreshPrincipalFilter(users), AuthorizationFilter.class)
            // Doğrulanmamış e-postayla işlem yapılamaz (bkz. EpostaDogrulamaFiltresi)
            .addFilterBefore(new EpostaDogrulamaFiltresi(), AuthorizationFilter.class)
            // Kaba kuvvet denemeleri kimlik doğrulamaya ulaşmadan durdurulur
            .addFilterBefore(new LoginRateLimitFilter(attempts), UsernamePasswordAuthenticationFilter.class)
            .authorizeHttpRequests(auth -> {
                // Canlı akış (SSE) kapanırken istek zincirden ikinci kez geçer. İlk geçişte yetkisi denetlendi;
                // üye bu arada çıkış yaptıysa ikinci denetim yanıt gönderilmişken hata fırlatıp günlüğü dolduruyordu.
                auth.dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll();
                // H2 konsolu yalnızca açıkken (geliştirme) erişilebilir; üretimde kural hiç eklenmez
                if (h2ConsoleEnabled) auth.requestMatchers("/h2/**").permitAll();
                auth
                // Herkese açık: tanıtım sayfaları, keşif ve kitap detayı, kimlik, statik dosyalar.
                // Öğrenci belgeleri BİLEREK dışarıda: yalnızca /admin ucundan erişilir.
                .requestMatchers("/", "/sss", "/kurallar", "/gizlilik", "/iletisim",
                        "/aydinlatma", "/kosullar", "/hesap-silme",
                        "/kesfet/**", "/kesfet", "/kitap/**", "/istekler", "/register", "/login",
                        "/sifremi-unuttum", "/sifre-sifirla", "/eposta-dogrula", "/uygulamada-ac/**",
                        "/css/**", "/js/**", "/fonts/**", "/webjars/**", "/uploads/covers/**",
                        "/favicon.ico", "/favicon.svg", "/error", "/saglik",
                        // Android App Links doğrulaması kimliksiz ve yönlendirmesiz okunmalı
                        "/.well-known/assetlinks.json").permitAll()
                .requestMatchers("/admin/**").hasRole("ADMIN")
                    .anyRequest().authenticated();
            })
            .formLogin(form -> form
                .loginPage("/login")
                .loginProcessingUrl("/login")
                .usernameParameter("email")
                .passwordParameter("password")
                .successHandler(LoginAttemptHandlers.success(attempts, sayfaIstekleri))
                .failureHandler(LoginAttemptHandlers.failure(attempts))
                .permitAll()
            )
            .rememberMe(remember -> remember
                .rememberMeServices(rememberMeServices)
            )
            .logout(logout -> logout
                .logoutUrl("/logout")
                .logoutSuccessUrl("/?cikis")
                .addLogoutHandler(new OturumCerezleriniSil(oturumCerezSecure,
                        oturumCerezAdi, KitapplaRememberMeServices.REMEMBER_ME_COOKIE_NAME))
                .permitAll()
            )
            // H2 konsolu için (yalnızca dev): konsol kapalıyken (üretim) CSRF istisnası da eklenmez
            .csrf(csrf -> {
                if (h2ConsoleEnabled) csrf.ignoringRequestMatchers(new AntPathRequestMatcher("/h2/**"));
            })
            .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()));

        return http.build();
    }
}
