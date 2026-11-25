package app.kitappla.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.ColumnDefault;

import java.time.Instant;

@Entity
@Table(name = "claims", uniqueConstraints = @UniqueConstraint(columnNames = {"donation_id", "student_id"}),
       indexes = @Index(name = "ix_claims_student_created", columnList = "student_id, createdAt"))
@Getter
@Setter
public class Claim {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Donation donation;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private User student;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @ColumnDefault("'MATCHED'")
    private ClaimStatus status = ClaimStatus.MATCHED;

    @Embedded
    private Meeting meeting = new Meeting();

    private Instant shippedAt;
    private Instant deliveredAt;

    /** Teşekkür notunun gönderildiği an; not bir kez gönderilir. */
    private Instant thankedAt;

    @Column(nullable = false, updatable = false)
    @ColumnDefault("CURRENT_TIMESTAMP")
    private Instant createdAt = Instant.now();

    /**
     * JPA, tüm sütunları null olan gömülü nesneyi null olarak yükler; bu yüzden
     * getter boş bir Meeting üretir. Aksi halde eski kayıtlarda NPE oluşur.
     */
    public Meeting getMeeting() {
        if (meeting == null) meeting = new Meeting();
        return meeting;
    }
}
