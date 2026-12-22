package app.kitappla.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.ColumnDefault;

import java.time.Instant;

/** Bir üyenin başka bir üyeyi engellemesi. Etkisi iki yönlüdür (bkz. EngelService). */
@Entity
@Table(name = "user_blocks",
       uniqueConstraints = @UniqueConstraint(name = "uq_user_blocks", columnNames = {"blocker_id", "blocked_id"}),
       indexes = @Index(name = "ix_user_blocks_blocked", columnList = "blocked_id"))
@Getter
@Setter
public class UserBlock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "blocker_id", updatable = false)
    private User blocker;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "blocked_id", updatable = false)
    private User blocked;

    @Column(nullable = false, updatable = false)
    @ColumnDefault("CURRENT_TIMESTAMP")
    private Instant createdAt = Instant.now();
}
