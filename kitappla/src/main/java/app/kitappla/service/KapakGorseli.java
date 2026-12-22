package app.kitappla.service;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Iterator;
import java.util.concurrent.Semaphore;

/**
 * Kapak görsellerini tek biçime (JPEG) ve istenen boya indirir.
 *
 * <p>Yeniden kodlama üç işi birden görür: boyutu düşürür (WEBP/GIF/PNG kapaklar 3 MB'a kadar olduğu gibi
 * sunuluyordu), telefonun EXIF yönünü piksellere uygular (aksi hâlde küçültülen fotoğraf yan durur) ve
 * EXIF'i, içindeki konum bilgisiyle birlikte atar.</p>
 */
final class KapakGorseli {

    private static final float KALITE = 0.78f;

    /**
     * Aynı anda en fazla iki görsel çözülür. 40 megapiksellik bir kapak çözülürken onlarca MB ister;
     * sınırsız eşzamanlılık küçük bellekli sunucuda yığını taşırabilirdi.
     */
    private static final Semaphore SIRA = new Semaphore(2, true);

    static {
        // Eklentiler (WEBP okuyucu) uygulamanın sınıf yükleyicisiyle bir kez taranır
        ImageIO.scanForPlugins();
        ImageIO.setUseCache(false);
    }

    private KapakGorseli() {
    }

    /**
     * {@code kaynak}'ı en fazla {@code enCokGenislik} x {@code enCokYukseklik} boyunda JPEG olarak {@code hedef}'e yazar.
     * Küçük görsel büyütülmez. Dosya önce geçici ada yazılıp taşınır: yarım dosya hiçbir zaman sunulmaz.
     *
     * @return görsel çözülemiyorsa {@code false}; bu durumda {@code hedef}'e dokunulmaz
     */
    static boolean jpegYaz(Path kaynak, Path hedef, int enCokGenislik, int enCokYukseklik) throws IOException {
        SIRA.acquireUninterruptibly();
        try {
            BufferedImage resim = oku(kaynak, enCokGenislik, enCokYukseklik);
            if (resim == null) return false;
            BufferedImage sonuc = ciz(resim, exifYonu(kaynak), enCokGenislik, enCokYukseklik);
            Path gecici = Files.createTempFile(hedef.toAbsolutePath().getParent(), "kapak-", ".tmp");
            try {
                yaz(sonuc, gecici);
                Files.move(gecici, hedef, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(gecici);
            }
            return true;
        } catch (RuntimeException e) {
            throw new IOException("Görsel işlenemedi", e);   // bozuk dosyada okuyucular çalışma zamanı hatası da atar
        } finally {
            SIRA.release();
        }
    }

    /** Hedefin en az iki katı kalacak şekilde seyrelterek çözer: dev fotoğraf tam boyda belleğe alınmaz. */
    private static BufferedImage oku(Path dosya, int w, int h) throws IOException {
        try (ImageInputStream giris = ImageIO.createImageInputStream(dosya.toFile())) {
            if (giris == null) return null;
            Iterator<ImageReader> okuyucular = ImageIO.getImageReaders(giris);
            if (!okuyucular.hasNext()) return null;
            ImageReader okuyucu = okuyucular.next();
            try {
                okuyucu.setInput(giris, false, true);
                int kisa = Math.min(okuyucu.getWidth(0), okuyucu.getHeight(0));
                int adim = Math.max(1, kisa / (2 * Math.min(w, h)));
                ImageReadParam secenek = okuyucu.getDefaultReadParam();
                secenek.setSourceSubsampling(adim, adim, 0, 0);
                return okuyucu.read(0, secenek);
            } finally {
                okuyucu.dispose();
            }
        }
    }

    private static BufferedImage ciz(BufferedImage k, int yon, int enCokGenislik, int enCokYukseklik) {
        boolean yatik = yon >= 5;
        int dw = yatik ? k.getHeight() : k.getWidth();
        int dh = yatik ? k.getWidth() : k.getHeight();
        double oran = Math.min(1, Math.min((double) enCokGenislik / dw, (double) enCokYukseklik / dh));

        // Yarılayarak küçültme: tek adımda çok küçültmek pürüzlü (ve daha büyük) dosya üretir
        BufferedImage ara = k;
        double kalan = oran;
        while (kalan < 0.5) {
            ara = olcekle(ara, Math.max(1, ara.getWidth() / 2), Math.max(1, ara.getHeight() / 2));
            kalan *= 2;
        }

        int w = Math.max(1, (int) Math.round(dw * oran));
        int h = Math.max(1, (int) Math.round(dh * oran));
        BufferedImage hedef = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = kalem(hedef);
        AffineTransform t = new AffineTransform();
        t.scale((double) w / dw, (double) h / dh);
        t.concatenate(yonDonusumu(yon, dw, dh));
        t.scale((double) k.getWidth() / ara.getWidth(), (double) k.getHeight() / ara.getHeight());
        g.drawImage(ara, t, null);
        g.dispose();
        return hedef;
    }

    private static BufferedImage olcekle(BufferedImage k, int w, int h) {
        BufferedImage r = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = kalem(r);
        g.drawImage(k, 0, 0, w, h, null);
        g.dispose();
        return r;
    }

    /** JPEG saydamlık taşımaz: saydam alanlar siyah değil beyaz görünsün. */
    private static Graphics2D kalem(BufferedImage r) {
        Graphics2D g = r.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, r.getWidth(), r.getHeight());
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        return g;
    }

    /** EXIF yönünü (1-8) uygulayan dönüşüm; {@code w} ve {@code h} döndürülmüş görselin boyutlarıdır. */
    private static AffineTransform yonDonusumu(int yon, int w, int h) {
        return switch (yon) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);
            case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
            case 6 -> new AffineTransform(0, 1, -1, 0, w, 0);
            case 7 -> new AffineTransform(0, -1, -1, 0, w, h);
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, h);
            default -> new AffineTransform();
        };
    }

    private static void yaz(BufferedImage resim, Path dosya) throws IOException {
        ImageWriter yazici = ImageIO.getImageWritersByFormatName("jpg").next();
        try (ImageOutputStream cikis = ImageIO.createImageOutputStream(dosya.toFile())) {
            ImageWriteParam p = yazici.getDefaultWriteParam();
            p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            p.setCompressionQuality(KALITE);
            p.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);   // yavaş hatta önce bulanık bütün, sonra ayrıntı
            yazici.setOutput(cikis);
            yazici.write(null, new IIOImage(resim, null, null), p);
        } finally {
            yazici.dispose();
        }
    }

    /** JPEG'in EXIF yön etiketi (0x0112); yoksa, okunamazsa ya da dosya JPEG değilse 1 (düz). */
    static int exifYonu(Path dosya) {
        try (InputStream ham = Files.newInputStream(dosya);
             DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(ham))) {
            if (in.readUnsignedShort() != 0xFFD8) return 1;
            while (true) {
                int isaret = in.readUnsignedShort();
                if ((isaret & 0xFF00) != 0xFF00 || isaret == 0xFFDA) return 1;
                int uzunluk = in.readUnsignedShort() - 2;
                if (uzunluk < 0) return 1;
                if (isaret != 0xFFE1) {
                    in.skipNBytes(uzunluk);
                    continue;
                }
                byte[] b = in.readNBytes(uzunluk);
                if (b.length < 14 || b[0] != 'E' || b[1] != 'x' || b[2] != 'i' || b[3] != 'f') continue;
                ByteBuffer tiff = ByteBuffer.wrap(b, 6, b.length - 6).slice();
                tiff.order(tiff.get(0) == 'I' ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
                int ifd = tiff.getInt(4);
                int adet = tiff.getShort(ifd) & 0xFFFF;
                for (int i = 0; i < adet; i++) {
                    int giris = ifd + 2 + i * 12;
                    if ((tiff.getShort(giris) & 0xFFFF) == 0x0112) {
                        int yon = tiff.getShort(giris + 8);
                        return yon >= 1 && yon <= 8 ? yon : 1;
                    }
                }
                return 1;
            }
        } catch (IOException | RuntimeException e) {
            return 1;
        }
    }
}
