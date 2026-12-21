package vn.brightpath.booking.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.brightpath.booking.domain.Room;

public interface RoomRepository extends JpaRepository<Room, String> {
}
