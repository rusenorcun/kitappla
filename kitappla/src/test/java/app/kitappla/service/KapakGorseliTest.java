package app.kitappla.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

/** Kapakların JPEG'e çevrilmesi: yön, saydamlık, biçim ve küçük boy. */
class KapakGorseliTest {

    @TempDir Path dir;

    /** Sol yarısı kırmızı, sağ yarısı mavi yatay görsel. */
    private static BufferedImage ikiRenk(int w, int h) {
        BufferedImage r = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = r.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, w / 2, h);
        g.setColor(Color.BLUE);
        g.fillRect(w / 2, 0, w - w / 2, h);
        g.dispose();
        return r;
    }

    /** JPEG'in SOI işaretinden sonrasına yalnızca yön etiketi taşıyan bir EXIF parçası ekler. */
    private static byte[] exifli(BufferedImage r, int yon) throws Exception {
        ByteArrayOutputStream ham = new ByteArrayOutputStream();
        ImageIO.write(r, "jpg", ham);
        byte[] j = ham.toByteArray();
        byte[] exif = {'E', 'x', 'i', 'f', 0, 0, 'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1,
                0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, (byte) yon, 0, 0, 0, 0, 0, 0};
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(j, 0, 2);
        out.write(0xFF);
        out.write(0xE1);
        out.write(0);
        out.write(exif.length + 2);
        out.write(exif);
        out.write(j, 2, j.length - 2);
        return out.toByteArray();
    }

    private static boolean kirmizi(int rgb) {
        Color c = new Color(rgb);
        return c.getRed() > 200 && c.getBlue() < 60;
    }

    private static boolean mavi(int rgb) {
        Color c = new Color(rgb);
        return c.getBlue() > 200 && c.getRed() < 60;
    }

    @Test
    void telefonFotografininExifYonuPiksellereUygulanirVeExifAtilir() throws Exception {
        Path k = dir.resolve("a.jpg");
        Path h = dir.resolve("b.jpg");
        // 6: saat yönünde 90° -> sol yarı üste gelir
        Files.write(k, exifli(ikiRenk(1600, 1200), 6));
        assertThat(KapakGorseli.exifYonu(k)).isEqualTo(6);
        assertThat(KapakGorseli.jpegYaz(k, h, 600, 10_000)).isTrue();

        BufferedImage s = ImageIO.read(h.toFile());
        assertThat(s.getWidth()).isEqualTo(600);
        assertThat(s.getHeight()).isEqualTo(800);
        assertThat(kirmizi(s.getRGB(300, 100))).isTrue();
        assertThat(mavi(s.getRGB(300, 700))).isTrue();
        assertThat(new String(Files.readAllBytes(h), StandardCharsets.ISO_8859_1)).doesNotContain("Exif");
    }

    @Test
    void digerYonlerDeDogruCizilir() throws Exception {
        Path k = dir.resolve("a.jpg");
        Path h = dir.resolve("b.jpg");
        Files.write(k, exifli(ikiRenk(800, 400), 8));   // saat yönünün tersine 90° -> sol yarı alta
        KapakGorseli.jpegYaz(k, h, 480, 480);
        BufferedImage s = ImageIO.read(h.toFile());
        assertThat(s.getWidth()).isEqualTo(240);
        assertThat(mavi(s.getRGB(120, 60))).isTrue();
        assertThat(kirmizi(s.getRGB(120, 420))).isTrue();

        Files.write(k, exifli(ikiRenk(800, 400), 3));   // 180° -> sol yarı sağa
        KapakGorseli.jpegYaz(k, h, 480, 480);
        s = ImageIO.read(h.toFile());
        assertThat(mavi(s.getRGB(60, 120))).isTrue();
        assertThat(kirmizi(s.getRGB(420, 120))).isTrue();
    }

    @Test
    void saydamAlanSiyahDegilBeyazOlur() throws Exception {
        Path k = dir.resolve("a.png");
        Path h = dir.resolve("b.jpg");
        ImageIO.write(new BufferedImage(100, 150, BufferedImage.TYPE_INT_ARGB), "png", k.toFile());
        KapakGorseli.jpegYaz(k, h, 600, 600);
        Color c = new Color(ImageIO.read(h.toFile()).getRGB(50, 75));
        assertThat(c.getRed()).isGreaterThan(245);
    }

    @Test
    void webpCozulupJpegeCevrilir() throws Exception {
        // 1x1 kayıpsız WEBP
        Path k = dir.resolve("a.webp");
        Path h = dir.resolve("b.jpg");
        Files.write(k, Base64.getDecoder().decode("UklGRhoAAABXRUJQVlA4TA0AAAAvAAAAEAcQERGIiP4HAA=="));
        assertThat(CoverService.gercektenGorsel(k)).isTrue();
        assertThat(CoverService.boyutUygun(k)).isTrue();
        assertThat(KapakGorseli.jpegYaz(k, h, 600, 600)).isTrue();
        assertThat(ImageIO.read(h.toFile()).getWidth()).isEqualTo(1);
    }

    @Test
    void eskiKapaginKucukBoyuIlkIstekteUretilir() throws Exception {
        CoverService covers = new CoverService(dir.toString());
        Path kapaklar = Files.createDirectories(dir.resolve("covers"));
        ImageIO.write(ikiRenk(600, 900), "png", kapaklar.resolve("eski.png").toFile());
        Files.write(kapaklar.resolve("bozuk.webp"), new byte[]{1, 2, 3});

        BufferedImage kucuk = ImageIO.read(covers.kucukBoy("eski.png").toFile());
        assertThat(kucuk.getHeight()).isEqualTo(CoverService.KUCUK_KENAR);
        assertThat(covers.kucukBoy("bozuk.webp")).isEqualTo(kapaklar.resolve("bozuk.webp"));
        assertThat(covers.kucukBoy("yok.jpg")).isNull();
        assertThat(covers.kucukBoy("../eski.png")).isNull();
    }
}
