package vn.brightpath.booking.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Takes and frees 30-minute slots. The UNIQUE key on (resource, day, slot) is what actually
 * refuses a double-booking; this class only turns that refusal into something readable.
 */
@Component
public class ReservationDao {

    public enum Resource { TUTOR, ROOM, STUDENT }

    /** The slot that was already held, and by which bookings. */
    public record Clash(Resource resource, String resourceId, LocalDate day, LocalTime slot, List<Long> heldByBookingIds) {}

    /** Thrown after a slot is found to be taken. The caller rolls back and reports it. */
    public static class SlotTaken extends RuntimeException {
        private final transient Clash clash;
        SlotTaken(Clash clash) { super("slot taken: " + clash); this.clash = clash; }
        public Clash clash() { return clash; }
    }

    private final JdbcClient jdbc;

    public ReservationDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Reserves every 30-minute slot of [start, start+duration). Throws SlotTaken if any is held. */
    public void reserve(Resource resource, String resourceId, LocalDate day, LocalTime start, int durationMin,
                        long lessonId, Long bookingId) {
        for (LocalTime slot : slots(start, durationMin)) {
            try {
                jdbc.sql("""
                        insert into reservation (resource_type, resource_id, day, slot_start, lesson_id, booking_id)
                        values (:type, :rid, :day, :slot, :lesson, :booking)""")
                        .param("type", resource.name()).param("rid", resourceId).param("day", day)
                        .param("slot", slot).param("lesson", lessonId).param("booking", bookingId)
                        .update();
            } catch (DuplicateKeyException e) {
                throw new SlotTaken(new Clash(resource, resourceId, day, slot, holders(resource, resourceId, day, slot)));
            }
        }
    }

    /** True if every slot is free. Used by the importer, which must not throw on the centre's own past clashes. */
    public boolean isFree(Resource resource, String resourceId, LocalDate day, LocalTime start, int durationMin) {
        for (LocalTime slot : slots(start, durationMin)) {
            Integer n = jdbc.sql("select count(*) from reservation where resource_type=:t and resource_id=:r and day=:d and slot_start=:s")
                    .param("t", resource.name()).param("r", resourceId).param("d", day).param("s", slot)
                    .query(Integer.class).single();
            if (n > 0) return false;
        }
        return true;
    }

    public void releaseBooking(long bookingId) {
        jdbc.sql("delete from reservation where booking_id = :b").param("b", bookingId).update();
    }

    public void releaseLesson(long lessonId) {
        jdbc.sql("delete from reservation where lesson_id = :l and resource_type in ('TUTOR','ROOM')").param("l", lessonId).update();
    }

    /** How many different lessons the tutor already has that day (a pair counts once). */
    public int tutorLessonsOn(String tutorId, LocalDate day) {
        return jdbc.sql("select count(distinct lesson_id) from reservation where resource_type='TUTOR' and resource_id=:t and day=:d")
                .param("t", tutorId).param("d", day).query(Integer.class).single();
    }

    private List<Long> holders(Resource resource, String resourceId, LocalDate day, LocalTime slot) {
        // STUDENT rows point at one booking; TUTOR/ROOM rows point at a lesson that may hold a pair.
        return jdbc.sql("""
                select distinct coalesce(r.booking_id, b.id) from reservation r
                left join booking b on b.lesson_id = r.lesson_id and r.booking_id is null and b.status <> 'CANCELLED'
                where r.resource_type=:t and r.resource_id=:r and r.day=:d and r.slot_start=:s""")
                .param("t", resource.name()).param("r", resourceId).param("d", day).param("s", slot)
                .query(Long.class).list();
    }

    static List<LocalTime> slots(LocalTime start, int durationMin) {
        List<LocalTime> slots = new ArrayList<>();
        for (int m = 0; m < durationMin; m += 30) slots.add(start.plusMinutes(m));
        return slots;
    }
}
