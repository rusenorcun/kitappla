package app.kitappla.config;

import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RememberMeAnahtariTest {

    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(RememberMeAnahtariTest.class);
    private static final String GUCLU = "x".repeat(40);

    @Test
    void uretimdeZayifAnahtarlaAcilmaz() {
        for (String zayif : new String[]{null, "", "  ", RememberMeAnahtari.VARSAYILAN,
                "kitappla-prod-secret-remember-me-key", "kisa-anahtar"}) {
            assertThatThrownBy(() -> RememberMeAnahtari.coz(zayif, true, LOG))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("KITAPPLA_REMEMBER_ME_KEY");
        }
    }

    @Test
    void uretimdeGucluAnahtarKabulEdilir() {
        assertThat(RememberMeAnahtari.coz(GUCLU, true, LOG)).isEqualTo(GUCLU);
    }

    @Test
    void gelistirmedeBosAnahtarVarsayilanaDuserAmaAcilir() {
        assertThat(RememberMeAnahtari.coz("", false, LOG)).isEqualTo(RememberMeAnahtari.VARSAYILAN);
        assertThat(RememberMeAnahtari.coz("kisa", false, LOG)).isEqualTo("kisa");
    }

    @Test
    void prodPropertiesIcindeZayifVarsayilanYok() throws Exception {
        var prod = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application-prod.properties"));
        assertThat(prod.getProperty("kitappla.security.remember-me.key"))
                .isEqualTo("${KITAPPLA_REMEMBER_ME_KEY:}");
    }
}
