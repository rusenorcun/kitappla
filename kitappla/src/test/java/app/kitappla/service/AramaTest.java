package app.kitappla.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AramaTest {

    @Test
    void buyukNoktaliIVeritabanininHerIkiKucultmesiyleDeEslesir() {
        assertThat(Arama.desen("İnce")).isEqualTo("%i%nce%");
    }

    @Test
    void jokerKarakterleriHarfOlarakAranir() {
        assertThat(Arama.desen("50%_a")).isEqualTo("%50\\%\\_a%");
    }
}
