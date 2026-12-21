package vn.brightpath.booking.repo;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.brightpath.booking.domain.BookingChange;

public interface BookingChangeRepository extends JpaRepository<BookingChange, Long> {
    List<BookingChange> findByBookingIdOrderByIdAsc(Long bookingId);
}
