package vn.brightpath.booking.repo;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import vn.brightpath.booking.domain.Booking;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    @Query("""
            select b from Booking b join fetch b.lesson l join fetch l.tutor join fetch l.room join fetch b.student
            where (:day is null or l.day = :day) and (:tutorId is null or l.tutor.id = :tutorId)
            order by l.day, l.startTime, b.id""")
    List<Booking> search(LocalDate day, String tutorId);

    @Query("""
            select b from Booking b join fetch b.lesson l join fetch l.tutor join fetch l.room join fetch b.student
            where b.id = :id""")
    java.util.Optional<Booking> findDetailed(Long id);

    @Query("select b from Booking b join fetch b.student where b.lesson.id = :lessonId and b.status <> 'CANCELLED' order by b.id")
    List<Booking> findActiveInLesson(Long lessonId);
}
