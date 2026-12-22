package app.kitappla.service;

import app.kitappla.domain.Book;
import app.kitappla.repo.BookRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * Merkezi kitap veri tabanı. Aynı ad + yazar ikinci kez oluşturulmaz (find-or-create);
 * alışveriş linki verilirse eksik alanlar OpenGraph'tan doldurulur.
 */
@Service
public class BookService {

    /** books.title sütununun uzunluğu. */
    private static final int EN_UZUN_AD = 255;

    private final BookRepository books;
    private final OpenGraphService openGraph;
    private final CoverService covers;

    public BookService(BookRepository books, OpenGraphService openGraph, CoverService covers) {
        this.books = books;
        this.openGraph = openGraph;
        this.covers = covers;
    }

    private static String clean(String s, int max) {
        if (s == null) return null;
        String t = s.trim();
        if (t.isEmpty()) return null;
        return t.length() > max ? t.substring(0, max) : t;
    }

    /** Ad + yazar eşleşmesiyle mevcut kitabı bulur (büyük/küçük harf duyarsız). */
    public Optional<Book> find(String title, String author) {
        String t = clean(title, EN_UZUN_AD);
        if (t == null) return Optional.empty();
        String a = clean(author, 200);
        return books.findFirstByTitleAndAuthorNormalized(t, a);
    }

    public List<Book> search(String query) {
        String q = clean(query, 100);
        if (q == null) return books.findTop50ByOrderByTitleAsc();
        return books.findTop50ByTitleContainingIgnoreCaseOrAuthorContainingIgnoreCaseOrderByTitleAsc(q, q);
    }

    /**
     * Kitabı bulur, yoksa oluşturur. Link verilmişse ve başlık/kapak eksikse
     * OpenGraph'tan tamamlanır. Başlık hiçbir şekilde çıkarılamazsa hata verir.
     * <p>
     * Bilerek işlem (transaction) açmaz: sayfa ve kapak indirme dış siteye bağlıdır ve
     * saniyeler sürebilir. İşlem içinde yapıldığında her istek bu süre boyunca havuzdan bir
     * veritabanı bağlantısı tutuyor, yavaş sitelere birkaç eşzamanlı ekleme havuzu
     * tüketebiliyordu. Okuma ve kayıtlar depo çağrılarının kendi kısa işlemlerinde yapılır.
     */
    public Book findOrCreate(String title, String author, String purchaseLink, String coverUrl,
                             String description, Long createdBy) {
        String t = clean(title, EN_UZUN_AD);
        String a = clean(author, 200);
        String link = clean(purchaseLink, 1000);
        if (link != null && !link.matches("(?i)^https?://.+")) {
            link = null;
        }
        String cover = clean(coverUrl, 1000);
        String desc = clean(description, 1000);

        // Link varsa eksikleri OpenGraph ile tamamla
        if (link != null && (t == null || cover == null || a == null || desc == null)) {
            BookMetadata meta = openGraph.fetch(link);
            if (t == null) t = clean(meta.title(), EN_UZUN_AD);
            if (cover == null) cover = clean(meta.imageUrl(), 1000);
            if (a == null) a = clean(meta.author(), 200);
            if (desc == null) desc = clean(meta.description(), 1000);
        }

        if (t == null) {
            throw new IllegalArgumentException(
                    "Kitap adı gerekli. Geçerli bir alışveriş linki verin ya da adı elle girin.");
        }

        // Kapak dışarıdan geliyorsa indirip kendimizde saklarız; adres olduğu gibi
        // tutulduğunda satış sitelerinin çoğu görseli bize göstermiyor.
        cover = clean(covers.saveFromUrl(cover), 1000);

        Optional<Book> existing = find(t, a);
        if (existing.isPresent()) {
            // Aynı kitap daha önce eksik bilgiyle eklenmiş olabilir; boş alanları tamamla.
            Book b = existing.get();
            boolean degisti = false;
            if (b.getCoverUrl() == null && cover != null) { b.setCoverUrl(cover); degisti = true; }
            if (b.getPurchaseLink() == null && link != null) { b.setPurchaseLink(link); degisti = true; }
            if (b.getDescription() == null && desc != null) { b.setDescription(desc); degisti = true; }
            return degisti ? books.save(b) : b;
        }

        Book b = new Book();
        b.setTitle(t);
        b.setAuthor(a);
        b.setPurchaseLink(link);
        b.setCoverUrl(cover);
        b.setDescription(desc);
        b.setCreatedBy(createdBy);
        return books.save(b);
    }

    /** Linkten üst veri önizlemesi (kaydetmeden). */
    public BookMetadata preview(String url) {
        return openGraph.fetch(url);
    }
}
