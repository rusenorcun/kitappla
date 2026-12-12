package app.kitappla.service;

import app.kitappla.security.LoginAttemptService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PasswordPolicyTest {

    @Test
    void gecerliSifreler() {
        assertNull(PasswordPolicy.violation("sifre123", null)); // demo hesap şifresi de uygun
        assertNull(PasswordPolicy.violation("Güçlü-Parola9", "a@b.com"));
    }

    @Test
    void ihlaller() {
        assertEquals("Şifre zorunludur.", PasswordPolicy.violation("  ", null));
        assertTrue(PasswordPolicy.violation("abc12", null).contains("en az 8"));
        assertTrue(PasswordPolicy.violation("sadeceharfler", null).contains("harf ve bir rakam"));
        assertTrue(PasswordPolicy.violation("123456789", null).contains("harf ve bir rakam"));
        assertTrue(PasswordPolicy.violation("a1".repeat(40), null).contains("en fazla"));
        assertTrue(PasswordPolicy.violation("ayse1234", "Ayse1234@okul.edu.tr").contains("aynı olamaz"));
    }

    @Test
    void validateFirlatir() {
        assertThrows(IllegalArgumentException.class, () -> PasswordPolicy.validate("kisa1"));
        assertDoesNotThrow(() -> PasswordPolicy.validate("uzunyeterli1"));
    }

    @Test
    void epostaMaskelenir() {
        String m = LoginAttemptService.maskEmail("ayse.yilmaz@okul.edu.tr");
        assertEquals("ay***@o***.tr", m);
        assertFalse(m.contains("yilmaz"));
        assertEquals("?", LoginAttemptService.maskEmail(null));
        assertFalse(LoginAttemptService.maskEmail("a\nb@x.com").contains("\n"));
    }
}
