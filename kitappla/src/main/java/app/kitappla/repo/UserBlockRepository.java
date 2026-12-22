package app.kitappla.repo;

import app.kitappla.domain.User;
import app.kitappla.domain.UserBlock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface UserBlockRepository extends JpaRepository<UserBlock, Long> {

    /** Üyenin engelledikleri, en yeni önce (engellenen birlikte çekilir). */
    @Query("select e from UserBlock e join fetch e.blocked where e.blocker = :uye order by e.createdAt desc, e.id desc")
    List<UserBlock> findMine(@Param("uye") User uye);

    Optional<UserBlock> findByIdAndBlocker(Long id, User blocker);

    boolean existsByBlockerAndBlocked(User blocker, User blocked);

    Optional<UserBlock> findByBlockerAndBlocked(User blocker, User blocked);

    /** Hangisi engellemiş olursa olsun iki üye arasında engel var mı. */
    @Query("""
           select count(e) > 0 from UserBlock e
           where (e.blocker.id = :a and e.blocked.id = :b) or (e.blocker.id = :b and e.blocked.id = :a)
           """)
    boolean aralarindaVar(@Param("a") Long a, @Param("b") Long b);

    /** Üyenin aralarında (iki yönden biriyle) engel bulunan herkes. */
    @Query("""
           select case when e.blocker.id = :uye then e.blocked.id else e.blocker.id end
           from UserBlock e where e.blocker.id = :uye or e.blocked.id = :uye
           """)
    Set<Long> karsiTarafIds(@Param("uye") Long uye);

    @Modifying
    @Query("delete from UserBlock e where e.blocker = :uye or e.blocked = :uye")
    void deleteByUye(@Param("uye") User uye);
}
