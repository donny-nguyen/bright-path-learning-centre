package vn.brightpath.booking.repo;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.brightpath.booking.domain.Student;

public interface StudentRepository extends JpaRepository<Student, Long> {
    Optional<Student> findByName(String name);
}
