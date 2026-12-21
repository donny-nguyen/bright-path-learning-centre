package vn.brightpath.booking.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.brightpath.booking.domain.Booking;
import vn.brightpath.booking.domain.BookingChange;
import vn.brightpath.booking.domain.BookingStatus;
import vn.brightpath.booking.domain.CancelledBy;
import vn.brightpath.booking.domain.ChangeType;
import vn.brightpath.booking.domain.Lesson;
import vn.brightpath.booking.domain.Room;
import vn.brightpath.booking.domain.Student;
import vn.brightpath.booking.domain.Tutor;
import vn.brightpath.booking.repo.BookingChangeRepository;
import vn.brightpath.booking.repo.BookingRepository;
import vn.brightpath.booking.repo.LessonRepository;
import vn.brightpath.booking.repo.RoomRepository;
import vn.brightpath.booking.repo.StudentRepository;
import vn.brightpath.booking.repo.TutorRepository;
import vn.brightpath.booking.service.ReservationDao.Resource;

/**
 * Create, move, cancel and no-show. Every public method is one transaction: either the whole change
 * (lesson, slots, booking, change record) happens, or none of it does.
 */
@Service
public class BookingService {

    /** Everything optional except what a plain booking needs; with pairWith, tutor/room/time come from the lesson being joined. */
    public record CreateCommand(String student, String tutorId, String roomId, LocalDate day, LocalTime start,
                                Integer durationMin, Long pairWith, String note) {}

    /** Only the fields that change are set. */
    public record MoveCommand(LocalDate day, LocalTime start, Integer durationMin, String tutorId, String roomId,
                              String reason) {}

    private final BookingRepository bookings;
    private final LessonRepository lessons;
    private final TutorRepository tutors;
    private final RoomRepository rooms;
    private final StudentRepository students;
    private final BookingChangeRepository changes;
    private final ReservationDao reservations;
    private final CentreRules rules;
    private final Clock clock;

    public BookingService(BookingRepository bookings, LessonRepository lessons, TutorRepository tutors,
                          RoomRepository rooms, StudentRepository students, BookingChangeRepository changes,
                          ReservationDao reservations, CentreRules rules, Clock clock) {
        this.bookings = bookings;
        this.lessons = lessons;
        this.tutors = tutors;
        this.rooms = rooms;
        this.students = students;
        this.changes = changes;
        this.reservations = reservations;
        this.rules = rules;
        this.clock = clock;
    }

    // ---- create -------------------------------------------------------------------------------------------

    @Transactional
    public BookingView create(CreateCommand c) {
        Instant now = clock.instant();
        String name = c.student() == null ? "" : c.student().trim();
        if (name.isEmpty()) throw new BadRequest("student is required");

        Lesson lesson;
        if (c.pairWith() != null) {
            lesson = lessonToJoin(c);
        } else {
            lesson = newLesson(c, now);
        }

        Student student = students.findByName(name).orElseGet(() -> students.save(new Student(name)));
        if (c.pairWith() != null) {
            bookings.findActiveInLesson(lesson.getId()).stream().filter(o -> o.getStudent().getId().equals(student.getId())).findFirst()
                    .ifPresent(o -> { throw new RuleViolation("STUDENT_CLASH", name + " is already in this lesson (" + o.getRef() + ").",
                            Map.of("conflictsWith", List.of(o.getRef()))); });
        }
        Booking booking = bookings.saveAndFlush(new Booking(lesson, student, c.note(), now));
        reserveStudent(booking, name);

        record(booking, ChangeType.CREATED, now, rules.afterCutoff(lesson.getDay(), now), null, null);
        return view(booking);
    }

    private Lesson newLesson(CreateCommand c, Instant now) {
        if (c.tutorId() == null || c.roomId() == null || c.day() == null || c.start() == null || c.durationMin() == null) {
            throw new BadRequest("tutorId, roomId, day, start and durationMin are required (or pairWith to join a lesson)");
        }
        rules.checkSlot(c.day(), c.start(), c.durationMin());
        requireFuture(c.day(), c.start(), now);

        Tutor tutor = lockTutor(c.tutorId());
        Room room = rooms.findById(c.roomId()).orElseThrow(() -> new NotFound("No room " + c.roomId()));
        requireTutorCapacity(tutor.getId(), c.day());

        Lesson lesson = lessons.saveAndFlush(new Lesson(tutor, room, c.day(), c.start(), c.durationMin()));
        reserveTutorAndRoom(lesson);
        return lesson;
    }

    private Lesson lessonToJoin(CreateCommand c) {
        if (c.tutorId() != null || c.roomId() != null || c.day() != null || c.start() != null || c.durationMin() != null) {
            throw new BadRequest("with pairWith the tutor, room and time come from the lesson being joined; leave them out");
        }
        Booking host = bookings.findDetailed(c.pairWith()).orElseThrow(() -> new NotFound("No booking " + c.pairWith()));
        Lesson lesson = host.getLesson();
        lockTutor(lesson.getTutor().getId());           // serialises two people joining the same lesson
        requireFuture(lesson.getDay(), lesson.getStartTime(), clock.instant());
        if (host.getStatus() != BookingStatus.BOOKED) {
            throw new RuleViolation("PAIR_NOT_POSSIBLE", "Booking " + host.getRef() + " is " + host.getStatus() + ", so it cannot be paired with.");
        }
        if (bookings.findActiveInLesson(lesson.getId()).size() >= 2) {
            throw new RuleViolation("PAIR_FULL", "That lesson already has two students.");
        }
        return lesson;
    }

    // ---- move ---------------------------------------------------------------------------------------------

    @Transactional
    public BookingView move(long id, MoveCommand c) {
        Instant now = clock.instant();
        Booking b = load(id);
        requireBooked(b, "moved");
        Lesson old = b.getLesson();
        requireNotStarted(old, now, "moved");

        LocalDate day = c.day() != null ? c.day() : old.getDay();
        LocalTime start = c.start() != null ? c.start() : old.getStartTime();
        int duration = c.durationMin() != null ? c.durationMin() : old.getDurationMin();
        String tutorId = c.tutorId() != null ? c.tutorId() : old.getTutor().getId();
        String roomId = c.roomId() != null ? c.roomId() : old.getRoom().getId();
        if (day.equals(old.getDay()) && start.equals(old.getStartTime()) && duration == old.getDurationMin()
                && tutorId.equals(old.getTutor().getId()) && roomId.equals(old.getRoom().getId())) {
            throw new BadRequest("Nothing to move: the booking is already there");
        }
        rules.checkSlot(day, start, duration);
        requireFuture(day, start, now);

        Map<String, Object> before = snapshot(b);
        LocalDate oldDay = old.getDay();
        Tutor tutor = lockTutor(tutorId);
        Room room = rooms.findById(roomId).orElseThrow(() -> new NotFound("No room " + roomId));

        boolean sharesLesson = bookings.findActiveInLesson(old.getId()).size() > 1;
        reservations.releaseBooking(b.getId());
        Lesson target;
        if (sharesLesson) {
            // Leaving an exam pair: the partner keeps the old lesson, this student gets a new one.
            requireTutorCapacity(tutorId, day);
            target = lessons.saveAndFlush(new Lesson(tutor, room, day, start, duration));
            b.moveTo(target);
        } else {
            reservations.releaseLesson(old.getId());
            requireTutorCapacity(tutorId, day);
            old.reschedule(tutor, room, day, start, duration);   // also clears any legacy violation tag: a moved row is a repaired row
            target = lessons.saveAndFlush(old);
        }
        reserveTutorAndRoom(target);
        bookings.saveAndFlush(b);
        reserveStudent(b, b.getStudent().getName());

        boolean told = rules.afterCutoff(oldDay, now) || rules.afterCutoff(day, now);
        record(b, ChangeType.MOVED, now, told, c.reason(), before);
        return view(b);
    }

    // ---- cancel / no-show ---------------------------------------------------------------------------------

    @Transactional
    public BookingView cancel(long id, CancelledBy by, String reason) {
        Instant now = clock.instant();
        if (by == null) throw new BadRequest("cancelledBy is required (FAMILY, TUTOR or CENTRE)");
        Booking b = load(id);
        requireBooked(b, "cancelled");
        Lesson lesson = b.getLesson();
        requireNotStarted(lesson, now, "cancelled; record a no-show instead");

        Map<String, Object> before = snapshot(b);
        b.cancel(by, reason, now);
        bookings.saveAndFlush(b);
        reservations.releaseBooking(b.getId());
        if (bookings.findActiveInLesson(lesson.getId()).isEmpty()) {
            reservations.releaseLesson(lesson.getId());     // cancelling frees the room and the tutor's slot
        }
        record(b, ChangeType.CANCELLED, now, rules.afterCutoff(lesson.getDay(), now), reason, before);
        return view(b);
    }

    @Transactional
    public BookingView noShow(long id) {
        Instant now = clock.instant();
        Booking b = load(id);
        requireBooked(b, "marked as a no-show");
        Lesson lesson = b.getLesson();
        if (now.isBefore(rules.startOf(lesson.getDay(), lesson.getStartTime()))) {
            throw new RuleViolation("NOT_STARTED", "The lesson has not started yet, so the student cannot be a no-show.");
        }
        Map<String, Object> before = snapshot(b);
        b.markNoShow();                                     // a no-show frees neither the room nor the slot
        bookings.saveAndFlush(b);
        record(b, ChangeType.NO_SHOW, now, rules.afterCutoff(lesson.getDay(), now), null, before);
        return view(b);
    }

    // ---- reads --------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<BookingView> list(LocalDate day, String tutorId) {
        return bookings.search(day, tutorId).stream().map(this::view).toList();
    }

    @Transactional(readOnly = true)
    public BookingView get(long id) {
        return view(load(id));
    }

    @Transactional(readOnly = true)
    public List<BookingView.Change> history(long id) {
        load(id);
        return changes.findByBookingIdOrderByIdAsc(id).stream().map(BookingView.Change::of).toList();
    }

    public static long parseRef(String ref) {
        try {
            return Long.parseLong(ref.startsWith("L") || ref.startsWith("l") ? ref.substring(1) : ref);
        } catch (NumberFormatException e) {
            throw new BadRequest("Not a booking reference: " + ref);
        }
    }

    // ---- helpers ------------------------------------------------------------------------------------------

    private Booking load(long id) {
        return bookings.findDetailed(id).orElseThrow(() -> new NotFound("No booking " + String.format("L%03d", id)));
    }

    private Tutor lockTutor(String tutorId) {
        return tutors.findByIdForUpdate(tutorId).orElseThrow(() -> new NotFound("No tutor " + tutorId));
    }

    private void requireBooked(Booking b, String verb) {
        if (b.getStatus() != BookingStatus.BOOKED) {
            throw new RuleViolation("BAD_STATE", "Booking " + b.getRef() + " is " + b.getStatus() + " and cannot be " + verb + ".");
        }
    }

    private void requireNotStarted(Lesson l, Instant now, String verb) {
        if (!now.isBefore(rules.startOf(l.getDay(), l.getStartTime()))) {
            throw new RuleViolation("LESSON_STARTED", "The lesson has already started and cannot be " + verb + ".");
        }
    }

    private void requireFuture(LocalDate day, LocalTime start, Instant now) {
        if (!now.isBefore(rules.startOf(day, start))) {
            throw new RuleViolation("IN_THE_PAST", "That time has already passed.",
                    Map.of("day", day.toString(), "start", start.toString()));
        }
    }

    /** The 6-a-day cap. The caller holds the tutor's row lock, so the count cannot change under us. */
    private void requireTutorCapacity(String tutorId, LocalDate day) {
        int existing = reservations.tutorLessonsOn(tutorId, day);
        if (existing >= rules.maxLessonsPerTutorPerDay()) {
            throw new RuleViolation("TUTOR_DAILY_CAP",
                    "Tutor " + tutorId + " already has " + existing + " lessons on " + day + "; the limit is "
                            + rules.maxLessonsPerTutorPerDay() + ".",
                    Map.of("tutorId", tutorId, "day", day.toString(), "lessons", existing));
        }
    }

    private void reserveTutorAndRoom(Lesson l) {
        try {
            reservations.reserve(Resource.TUTOR, l.getTutor().getId(), l.getDay(), l.getStartTime(), l.getDurationMin(), l.getId(), null);
            reservations.reserve(Resource.ROOM, l.getRoom().getId(), l.getDay(), l.getStartTime(), l.getDurationMin(), l.getId(), null);
        } catch (ReservationDao.SlotTaken e) {
            throw clash(e, e.clash().resource() == Resource.TUTOR ? "Tutor " : "Room ");
        }
    }

    private void reserveStudent(Booking b, String studentName) {
        Lesson l = b.getLesson();
        try {
            reservations.reserve(Resource.STUDENT, String.valueOf(b.getStudent().getId()), l.getDay(), l.getStartTime(),
                    l.getDurationMin(), l.getId(), b.getId());
        } catch (ReservationDao.SlotTaken e) {
            throw clash(e, studentName + " ");
        }
    }

    private RuleViolation clash(ReservationDao.SlotTaken e, String label) {
        var c = e.clash();
        List<String> refs = c.heldByBookingIds().stream().map(id -> String.format("L%03d", id)).toList();
        String subject = c.resource() == Resource.STUDENT ? label.trim() : label + c.resourceId();
        return new RuleViolation(c.resource() + "_CLASH",
                subject + " is already booked on " + c.day() + " at " + c.slot() + (refs.isEmpty() ? "" : " (" + String.join(", ", refs) + ")") + ".",
                Map.of("resource", c.resource().name(), "day", c.day().toString(), "slot", c.slot().toString(), "conflictsWith", refs));
    }

    private void record(Booking b, ChangeType type, Instant now, boolean afterCutoff, String reason, Map<String, Object> before) {
        changes.save(new BookingChange(b.getId(), type, now, afterCutoff, reason, before, snapshot(b)));
    }

    /** The state of a booking as the tutor would see it. This is what makes a later change visible as a change. */
    private Map<String, Object> snapshot(Booking b) {
        Lesson l = b.getLesson();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", b.getStatus().name());
        m.put("tutorId", l.getTutor().getId());
        m.put("roomId", l.getRoom().getId());
        m.put("day", l.getDay().toString());
        m.put("start", l.getStartTime().toString());
        m.put("durationMin", l.getDurationMin());
        if (b.getCancelledBy() != null) m.put("cancelledBy", b.getCancelledBy().name());
        return m;
    }

    private BookingView view(Booking b) {
        List<String> shared = bookings.findActiveInLesson(b.getLesson().getId()).stream()
                .filter(o -> !o.getId().equals(b.getId())).map(Booking::getRef).toList();
        return BookingView.of(b, shared);
    }
}
