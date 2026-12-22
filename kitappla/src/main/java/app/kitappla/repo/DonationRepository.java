package app.kitappla.repo;

import app.kitappla.domain.TargetLevel;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Page;
import java.util.Collection;
import app.kitappla.domain.Donation;
import app.kitappla.domain.DonationStatus;
import app.kitappla.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DonationRepository extends JpaRepository<Donation, Long> {

    /**
     * Şablonlar kitap ve bağışçıya eriştiği için ilişkiler birlikte çekilir
     * (open-in-view kapalı; ayrıca N+1 sorgusunu da önler).
     */
    @Query("""
           select d from Donation d
           join fetch d.book
           join fetch d.donor
           left join fetch d.preferredPoint
           where d.status = :status
           order by d.createdAt desc
           """)
    List<Donation> findOpenWithDetails(@Param("status") DonationStatus status);

    /**
     * Keşfet listesi. Seviye, arama ve "yalnızca kalan adedi olanlar" filtreleri ile sayfalama
     * veritabanında uygulanır. {@code desen} küçük harfli bir LIKE desenidir; "%" filtre yok demektir.
     * {@code bakan} listeyi açan üyedir (oturum yoksa -1): aralarında engel olan üyelerin ilanı gelmez.
     * Seviye seçilmemişse ({@code tumSeviyeler}) seviyesi boş kalmış eski kayıtlar da listelenir.
     */
    @Query(value = """
           select d from Donation d
           join fetch d.book b
           join fetch d.donor dn
           left join fetch d.preferredPoint
           where d.status = app.kitappla.domain.DonationStatus.OPEN and dn.blocked = false
             and not exists (select e.id from UserBlock e
                   where (e.blocker.id = :bakan and e.blocked.id = dn.id)
                      or (e.blocked.id = :bakan and e.blocker.id = dn.id))
             and (:tumSeviyeler = true or d.targetLevel in :seviyeler)
             and (lower(b.title) like :desen escape '\\' or lower(b.author) like :desen escape '\\')
             and (:yalnizcaKalan = false or d.quantity > (
                    select count(c) from Claim c
                    where c.donation = d
                      and c.status not in (app.kitappla.domain.ClaimStatus.NO_SHOW, app.kitappla.domain.ClaimStatus.CANCELLED)))
           order by d.createdAt desc, d.id desc
           """,
           countQuery = """
           select count(d) from Donation d join d.book b
           where d.status = app.kitappla.domain.DonationStatus.OPEN and d.donor.blocked = false
             and not exists (select e.id from UserBlock e
                   where (e.blocker.id = :bakan and e.blocked.id = d.donor.id)
                      or (e.blocked.id = :bakan and e.blocker.id = d.donor.id))
             and (:tumSeviyeler = true or d.targetLevel in :seviyeler)
             and (lower(b.title) like :desen escape '\\' or lower(b.author) like :desen escape '\\')
             and (:yalnizcaKalan = false or d.quantity > (
                    select count(c) from Claim c
                    where c.donation = d
                      and c.status not in (app.kitappla.domain.ClaimStatus.NO_SHOW, app.kitappla.domain.ClaimStatus.CANCELLED)))
           """)
    Page<Donation> findOpenPage(@Param("tumSeviyeler") boolean tumSeviyeler,
                                @Param("seviyeler") Collection<TargetLevel> seviyeler,
                                @Param("desen") String desen,
                                @Param("yalnizcaKalan") boolean yalnizcaKalan,
                                @Param("bakan") long bakan,
                                Pageable pageable);

    @Query("""
           select d from Donation d
           join fetch d.book
           join fetch d.donor
           left join fetch d.preferredPoint
           where d.id = :id
           """)
    Optional<Donation> findByIdWithDetails(@Param("id") Long id);

    /**
     * Satırı kilitleyip güncel hâlini okur. Sorguda bilerek {@code left join fetch} yoktur: PostgreSQL dış birleşimli
     * sorguyu kilitleyemediği için Hibernate önce kilitsiz okuyup sonra ayrıca kilitliyor, kilidi beklerken
     * değişen durum da eski hâliyle görünüyordu. İsteğe bağlı ilişkiler işlem içinde gerektiğinde yüklenir.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("""
           select d from Donation d
           join fetch d.book
           join fetch d.donor
           where d.id = :id
           """)
    Optional<Donation> findByIdWithDetailsForUpdate(@Param("id") Long id);

    @Query("""
           select d from Donation d
           join fetch d.book
           join fetch d.donor
           left join fetch d.preferredPoint
           where d.donor = :donor
           order by d.createdAt desc
           """)
    List<Donation> findByDonorWithDetails(@Param("donor") User donor);

    long countByStatus(DonationStatus status);
    long countByDonor(User donor);
}
