package vn.brightpath.booking.repo;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import vn.brightpath.booking.domain.Tutor;

public interface TutorRepository extends JpaRepository<Tutor, String> {

    /** Row lock on the tutor: two people booking the same tutor are served one after the other, so the daily cap cannot be raced. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Tutor t where t.id = :id")
    Optional<Tutor> findByIdForUpdate(String id);
}
