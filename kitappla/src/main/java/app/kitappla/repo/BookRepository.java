package app.kitappla.repo;

import app.kitappla.domain.Book;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BookRepository extends JpaRepository<Book, Long> {

    // Yazar null iken lower(:author) PostgreSQL'de bytea'ya çözümlenip hata verdiği için
    // null ve dolu yazar durumları ayrı sorgulardır.
    @org.springframework.data.jpa.repository.Query("""
           select b from Book b
           where lower(b.title) = lower(:title)
             and lower(b.author) = lower(:author)
           order by b.id asc
           """)
    List<Book> findAllByTitleAndAuthor(@org.springframework.data.repository.query.Param("title") String title,
                                       @org.springframework.data.repository.query.Param("author") String author);

    @org.springframework.data.jpa.repository.Query("""
           select b from Book b
           where lower(b.title) = lower(:title)
             and (b.author is null or b.author = '')
           order by b.id asc
           """)
    List<Book> findAllByTitleWithoutAuthor(@org.springframework.data.repository.query.Param("title") String title);

    default List<Book> findAllByTitleAndAuthorNormalized(String title, String author) {
        return author == null ? findAllByTitleWithoutAuthor(title) : findAllByTitleAndAuthor(title, author);
    }

    default Optional<Book> findFirstByTitleAndAuthorNormalized(String title, String author) {
        return findAllByTitleAndAuthorNormalized(title, author).stream().findFirst();
    }

    /** Arama metni yokken gösterilen ilk 50 kitap (tüm tabloyu okumadan). */
    List<Book> findTop50ByOrderByTitleAsc();
    List<Book> findTop50ByTitleContainingIgnoreCaseOrAuthorContainingIgnoreCaseOrderByTitleAsc(String t, String a);
}
