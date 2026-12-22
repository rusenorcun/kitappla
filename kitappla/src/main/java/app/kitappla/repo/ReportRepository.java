package app.kitappla.repo;

import app.kitappla.domain.Report;
import app.kitappla.domain.ReportKind;
import app.kitappla.domain.ReportStatus;
import app.kitappla.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ReportRepository extends JpaRepository<Report, Long> {

    /** Yönetim kuyruğu; şablonlar kişileri gösterdiği için birlikte çekilir. */
    @Query("""
           select r from Report r
           join fetch r.reporter
           left join fetch r.reportedUser
           left join fetch r.reviewedBy
           where r.status = :status
           order by r.createdAt asc
           """)
    List<Report> findByStatusWithUsers(@Param("status") ReportStatus status);

    @Query("""
           select r from Report r
           join fetch r.reporter
           left join fetch r.reportedUser
           left join fetch r.reviewedBy
           order by r.createdAt desc
           """)
    List<Report> findAllWithUsers();

    @Query("""
           select r from Report r
           join fetch r.reporter
           left join fetch r.reportedUser
           left join fetch r.reviewedBy
           where r.id = :id
           """)
    java.util.Optional<Report> findByIdWithUsers(@Param("id") Long id);

    /** Şikâyet edenin kendi kayıtları; "Şikâyetlerim" sayfası bunu gösterir. */
    @Query("""
           select r from Report r
           join fetch r.reporter
           left join fetch r.reportedUser
           left join fetch r.reviewedBy
           where r.reporter = :reporter
           order by r.createdAt desc
           """)
    List<Report> findByReporterWithUsers(@Param("reporter") User reporter);

    /** Aynı kişi aynı şeyi ikinci kez şikâyet etmesin. */
    boolean existsByReporterAndKindAndRefIdAndStatus(User reporter, ReportKind kind, Long refId,
                                                     ReportStatus status);

    /** Yöneticinin sohbeti okuyabilmesi bu kontrole bağlıdır. */
    boolean existsByKindAndRefIdAndStatus(ReportKind kind, Long refId, ReportStatus status);

    /** Üye hakkında bu durumda şikâyet var mı (açık inceleme varken hesap satırı korunur). */
    boolean existsByReportedUserAndStatus(User reportedUser, ReportStatus status);

    long countByStatus(ReportStatus status);

    void deleteByReporter(User reporter);

    @Modifying
    @Query("update Report r set r.reportedUser = null where r.reportedUser = :user")
    void nullifyReportedUser(@Param("user") User user);

    @Modifying
    @Query("update Report r set r.reviewedBy = null where r.reviewedBy = :user")
    void nullifyReviewedBy(@Param("user") User user);
}
