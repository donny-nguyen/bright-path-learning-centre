package vn.brightpath.booking.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.brightpath.booking.domain.Lesson;

public interface LessonRepository extends JpaRepository<Lesson, Long> {
}
