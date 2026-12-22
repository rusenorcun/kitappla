package app.kitappla.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.ColumnDefault;

import java.time.Instant;

@Entity
@Table(name = "users")
@Getter
@Setter
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false)
    private String passwordHash;

    @Column(nullable = false)
    @ColumnDefault("false")
    private boolean admin = false;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @ColumnDefault("'NONE'")
    private StudentStatus studentStatus = StudentStatus.NONE;

    @Enumerated(EnumType.STRING)
    private SchoolLevel schoolLevel;

    @Column(unique = true)
    private String documentNo;

    private String documentPath;

    @Column(length = 500)
    private String address;

    private String phone;

    /** Üyenin kampüsü; teslim noktaları ve buluşmalar buna göre önerilir. */
    @Enumerated(EnumType.STRING)
    private School school;

    @Column(unique = true)
    private String studentEmail;

    /**
     * Giriş e-postası bağlantıyla doğrulandı mı. Doğrulanmamış hesap oturum açabilir ama işlem
     * yapamaz (bkz. EpostaDogrulamaFiltresi). Varsayılan true: bu alan eklenmeden önce açılmış
     * hesaplar doğrulanmış sayılır; yeni kayıtta {@code UserService.register} false yapar.
     */
    @Column(nullable = false)
    @ColumnDefault("true")
    private boolean emailVerified = true;

    @Transient
    private boolean studentVerificationSent;

    /** Bu istekte hesap doğrulama bağlantısı teslim sırasına alındı mı (kayıt mesajı için). */
    @Transient
    private boolean emailVerificationSent;

    @Column(nullable = false)
    @ColumnDefault("false")
    private boolean blocked = false;

    /** Buluşmaya gelmediği bildirilen sefer sayısı; yönetim üye listesinde görür. */
    @Column(nullable = false)
    @ColumnDefault("0")
    private int noShowCount = 0;

    @Column(nullable = false, updatable = false)
    @ColumnDefault("CURRENT_TIMESTAMP")
    private Instant createdAt = Instant.now();

    /** Hesap silindiyse silinme anı; satır, karşı tarafların geçmişi bozulmasın diye anonim olarak kalır. */
    private Instant deletedAt;

    /** Kayıtta kabul edilen kullanım koşullarının sürümü ve kabul anı. */
    @Column(length = 20)
    private String termsVersion;

    private Instant termsAcceptedAt;

    /** Silinen üyenin karşı taraflara görünen adı. */
    public static final String SILINMIS_AD = "Silinmiş üye";

    @Transient
    public boolean isDeleted() {
        return deletedAt != null;
    }

    /** Öğrenci = belgesi onaylanmış üye */
    @Transient
    public boolean isStudent() {
        return studentStatus == StudentStatus.APPROVED;
    }

    @Transient
    public String getInitials() {
        if (name == null || name.isBlank()) return "?";
        String[] parts = name.trim().split("\\s+");
        String s = parts[0].substring(0, 1);
        if (parts.length > 1) s += parts[parts.length - 1].substring(0, 1);
        return s.toUpperCase(java.util.Locale.ROOT);
    }
}
