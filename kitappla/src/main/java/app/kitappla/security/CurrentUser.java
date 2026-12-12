package app.kitappla.security;

import app.kitappla.domain.User;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Oturumdaki kullanıcıya erişim için küçük yardımcı. */
public final class CurrentUser {

    private CurrentUser() {}

    /** Giriş yapılmamışsa null döner. */
    public static User get() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) return null;
        Object principal = auth.getPrincipal();
        if (principal instanceof AppUserDetails details) return details.getUser();
        return null;
    }

    /**
     * Oturum açmış kullanıcıyı döndürür; yoksa {@link AuthenticationCredentialsNotFoundException} (→ 401) fırlatır.
     * API uçları bunu kullanır: kimlik doğrulamasız çağrı metin eşlemesiyle değil, türüyle 401'e çevrilir.
     */
    public static User require() {
        User user = get();
        if (user == null) throw new AuthenticationCredentialsNotFoundException("Giriş yapmalısınız.");
        return user;
    }

    public static boolean isLoggedIn() {
        return get() != null;
    }
}
