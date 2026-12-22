package app.kitappla.web;

import app.kitappla.service.CoverService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;

/** Kapakların listelerde kullanılan küçük boyu. Asıl kapaklar WebConfig'teki statik kaynaktan sunulur. */
@Controller
public class KapakController {

    private final CoverService covers;

    public KapakController(CoverService covers) {
        this.covers = covers;
    }

    @GetMapping("/uploads/covers/kucuk/{ad}")
    public ResponseEntity<FileSystemResource> kucuk(@PathVariable String ad) throws IOException {
        Path dosya = covers.kucukBoy(ad);
        if (dosya == null) return ResponseEntity.notFound().build();
        // Küçük boy her zaman JPEG'dir, adı eski ".png" kapağınki olsa bile; asıl dosyaya düşülürse türü uzantısındadır
        boolean kucukMu = "kucuk".equals(dosya.getParent().getFileName().toString());
        MediaType tur = kucukMu ? MediaType.IMAGE_JPEG
                : org.springframework.http.MediaTypeFactory.getMediaType(ad).orElse(MediaType.APPLICATION_OCTET_STREAM);
        return ResponseEntity.ok()
                .contentType(tur)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                .body(new FileSystemResource(dosya));
    }
}
