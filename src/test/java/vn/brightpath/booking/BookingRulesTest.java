package vn.brightpath.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import vn.brightpath.booking.domain.BookingStatus;
import vn.brightpath.booking.domain.CancelledBy;
import vn.brightpath.booking.domain.ChangeType;
import vn.brightpath.booking.seed.SeedService;
import vn.brightpath.booking.service.BadRequest;
import vn.brightpath.booking.service.BookingService;
import vn.brightpath.booking.service.BookingService.CreateCommand;
import vn.brightpath.booking.service.BookingService.MoveCommand;
import vn.brightpath.booking.service.BookingView;
import vn.brightpath.booking.service.RuleViolation;

/**
 * Runs against a real MySQL (see README: docker/start-mysql.sh) because the point is that the
 * database itself refuses clashes. The clock is pinned to Fri 6 Mar 2026, 17:00 (+07:00), so the
 * 16:00 cut-off for Saturday has passed and the one for Sunday has not.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://localhost:3307/brightpath_test?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true",
        "spring.flyway.clean-disabled=false",
        "bright-path.seed-on-startup=false"})
class BookingRulesTest {

    static final LocalDate SAT = LocalDate.of(2026, 3, 7);
    static final LocalDate SUN = LocalDate.of(2026, 3, 8);
    static final LocalDate MON = LocalDate.of(2026, 3, 9);
    static final LocalDate TUE = LocalDate.of(2026, 3, 10);
    static final LocalDate WED = LocalDate.of(2026, 3, 11);

    @Autowired BookingService service;
    @Autowired SeedService seed;
    @Autowired Flyway flyway;
    @Autowired JdbcClient jdbc;

    SeedService.Result seeded;

    @BeforeEach
    void freshDatabaseWithTheExport() {
        flyway.clean();
        flyway.migrate();
        seeded = seed.load();
    }

    static CreateCommand lesson(String student, String tutor, String room, LocalDate day, String start, int minutes) {
        return new CreateCommand(student, tutor, room, day, LocalTime.parse(start), minutes, null, null);
    }

    static String codeOf(Runnable r) {
        RuleViolation v = catchThrowableOfType(r::run, RuleViolation.class);
        assertThat(v).as("expected a RuleViolation").isNotNull();
        return v.getCode();
    }

    // ---- the export --------------------------------------------------------------------------------------------

    @Test
    void exportLoadsAsItWasWithItsFourRuleBreaksTagged() {
        assertThat(seeded.tutors()).isEqualTo(3);
        assertThat(seeded.bookings()).isEqualTo(34);
        assertThat(seeded.violations()).containsOnly(
                Map.entry("L008", "student_clash"),     // Le Minh Chau with two tutors at 09:00 on 4 Mar
                Map.entry("L027", "tutor_daily_cap"),   // T1's seventh lesson on Fri 6 Mar
                Map.entry("L032", "centre_closed"),     // a Monday lesson
                Map.entry("L034", "tutor_clash"));      // T1 in R1 and R2 at 09:00 on 10 Mar
    }

    @Test
    void examPairIsOneLessonWithTwoStudents() {
        assertThat(service.get(9).sharedWith()).containsExactly("L010");
        assertThat(service.get(10).sharedWith()).containsExactly("L009");
    }

    // ---- clashes: refused with the booking in the way -----------------------------------------------------------

    @Test
    void studentCannotBeInTwoPlaces() {
        // L030: Bui An Nhien, Sat 15:00-16:00 with T1 in R1
        assertThatThrownBy(() -> service.create(lesson("Bui An Nhien", "T2", "R2", SAT, "15:30", 60)))
                .isInstanceOfSatisfying(RuleViolation.class, v -> {
                    assertThat(v.getCode()).isEqualTo("STUDENT_CLASH");
                    assertThat(v.getDetails().get("conflictsWith")).isEqualTo(List.of("L030"));
                });
    }

    @Test
    void tutorCannotBeInTwoPlaces() {
        assertThat(codeOf(() -> service.create(lesson("Do Van Kien", "T1", "R4", SAT, "15:30", 60)))).isEqualTo("TUTOR_CLASH");
    }

    @Test
    void roomCannotHoldTwoLessons() {
        assertThat(codeOf(() -> service.create(lesson("Do Van Kien", "T2", "R1", SAT, "15:30", 60)))).isEqualTo("ROOM_CLASH");
    }

    @Test
    void lessonsThatOnlyTouchDoNotClash() {
        // L030 ends at 16:00; this starts at 16:00
        assertThat(service.create(lesson("Do Van Kien", "T1", "R1", SAT, "16:00", 60)).status()).isEqualTo(BookingStatus.BOOKED);
    }

    @Test
    void aRefusedBookingLeavesNothingBehind() {
        long before = jdbc.sql("select count(*) from lesson").query(Long.class).single();
        assertThat(codeOf(() -> service.create(lesson("Brand New Student", "T1", "R4", SAT, "15:30", 60)))).isEqualTo("TUTOR_CLASH");
        assertThat(jdbc.sql("select count(*) from lesson").query(Long.class).single()).isEqualTo(before);
        assertThat(jdbc.sql("select count(*) from student where name = 'Brand New Student'").query(Long.class).single()).isZero();
    }

    // ---- the exam pair is the one allowed overlap ---------------------------------------------------------------

    @Test
    void twoStudentsMayShareALessonButNotThree() {
        BookingView pair = service.create(new CreateCommand("Vu Ha My", null, null, null, null, null, 29L, null));   // joins L029
        assertThat(pair.sharedWith()).containsExactly("L029");
        assertThat(pair.tutorId()).isEqualTo("T2");
        assertThat(codeOf(() -> service.create(new CreateCommand("Le Minh Chau", null, null, null, null, null, 29L, null))))
                .isEqualTo("PAIR_FULL");
    }

    @Test
    void aStudentCannotPairWithThemselvesOrWhileBusy() {
        // Nguyen Thi Ha is L029 herself
        assertThat(codeOf(() -> service.create(new CreateCommand("Nguyen Thi Ha", null, null, null, null, null, 29L, null))))
                .isEqualTo("STUDENT_CLASH");
    }

    // ---- other rules ---------------------------------------------------------------------------------------------

    @Test
    void mondaysAreClosed() {
        assertThat(codeOf(() -> service.create(lesson("Le Minh Chau", "T1", "R1", MON, "10:00", 60)))).isEqualTo("CENTRE_CLOSED");
    }

    @Test
    void lessonsMustBeInsideOpeningHoursAndOnTheHalfHour() {
        assertThat(codeOf(() -> service.create(lesson("Le Minh Chau", "T1", "R1", WED, "08:30", 60)))).isEqualTo("OUTSIDE_HOURS");
        assertThat(codeOf(() -> service.create(lesson("Le Minh Chau", "T1", "R1", WED, "21:00", 60)))).isEqualTo("OUTSIDE_HOURS");
        assertThat(codeOf(() -> service.create(lesson("Le Minh Chau", "T1", "R1", WED, "10:15", 60)))).isEqualTo("BAD_START");
        assertThat(codeOf(() -> service.create(lesson("Le Minh Chau", "T1", "R1", WED, "10:00", 45)))).isEqualTo("BAD_DURATION");
    }

    @Test
    void cannotBookTheDayThatAlreadyHappened() {
        assertThat(codeOf(() -> service.create(lesson("Le Minh Chau", "T3", "R3", LocalDate.of(2026, 3, 6), "10:00", 60))))
                .isEqualTo("IN_THE_PAST");
    }

    @Test
    void tutorCannotBeGivenASeventhLessonInADay() {
        String[] rooms = {"R1", "R2", "R3", "R4", "R5", "R6"};
        String[] times = {"09:00", "10:30", "12:00", "13:30", "15:00", "16:30"};
        BookingView last = null;
        for (int i = 0; i < 6; i++) {
            last = service.create(lesson("Student " + i, "T3", rooms[i], WED, times[i], 60));
        }
        assertThat(codeOf(() -> service.create(lesson("Student 6", "T3", "R1", WED, "18:00", 60)))).isEqualTo("TUTOR_DAILY_CAP");

        // cancelling one makes room again
        service.cancel(last.id(), CancelledBy.FAMILY, "changed mind");
        assertThat(service.create(lesson("Student 6", "T3", "R1", WED, "18:00", 60)).status()).isEqualTo(BookingStatus.BOOKED);
    }

    @Test
    void anExamPairCountsAsOneLessonForTheCap() {
        // 5 singles + a pair = 6 lessons for T3 on one day. The pair's second student does not count as a 7th.
        String[] times = {"09:00", "10:30", "12:00", "13:30", "15:00"};
        for (int i = 0; i < 5; i++) {
            service.create(lesson("Solo " + i, "T3", "R" + (i + 1), WED, times[i], 60));
        }
        BookingView host = service.create(lesson("Host", "T3", "R6", WED, "16:30", 60));
        assertThat(service.create(new CreateCommand("Guest", null, null, null, null, null, host.id(), null)).sharedWith())
                .containsExactly(host.ref());
    }

    // ---- cancel, no-show, move ----------------------------------------------------------------------------------

    @Test
    void cancellingFreesTheSlotForEveryone() {
        service.cancel(30, CancelledBy.TUTOR, "sick");
        assertThat(service.create(lesson("Bui An Nhien", "T2", "R2", SAT, "15:00", 60)).status()).isEqualTo(BookingStatus.BOOKED);
        assertThat(service.create(lesson("Do Van Kien", "T1", "R1", SAT, "15:00", 60)).status()).isEqualTo(BookingStatus.BOOKED);
    }

    @Test
    void cancellingOneOfAPairKeepsTheLessonForTheOther() {
        BookingView host = service.create(lesson("Host", "T3", "R3", WED, "10:00", 60));
        BookingView guest = service.create(new CreateCommand("Guest", null, null, null, null, null, host.id(), null));
        service.cancel(guest.id(), CancelledBy.FAMILY, null);
        // the host keeps the tutor and room: nobody else can take them
        assertThat(service.get(host.id()).status()).isEqualTo(BookingStatus.BOOKED);
        assertThat(service.get(host.id()).sharedWith()).isEmpty();
        assertThat(codeOf(() -> service.create(lesson("Someone Else", "T3", "R4", WED, "10:00", 60)))).isEqualTo("TUTOR_CLASH");
        // and once the host cancels too, the lesson is gone and the slot is free
        service.cancel(host.id(), CancelledBy.FAMILY, null);
        assertThat(service.create(lesson("Someone Else", "T3", "R3", WED, "10:00", 60)).status()).isEqualTo(BookingStatus.BOOKED);
    }

    @Test
    void cannotCancelOrMoveSomethingCancelledOrAlreadyHeld() {
        service.cancel(30, CancelledBy.FAMILY, null);
        assertThat(codeOf(() -> service.cancel(30, CancelledBy.FAMILY, null))).isEqualTo("BAD_STATE");
        assertThat(codeOf(() -> service.move(30, new MoveCommand(SUN, null, null, null, null, null)))).isEqualTo("BAD_STATE");
        assertThat(codeOf(() -> service.cancel(1, CancelledBy.FAMILY, null))).isEqualTo("LESSON_STARTED");
    }

    @Test
    void noShowKeepsTheSlotAndOnlyAfterTheLessonStarts() {
        assertThat(codeOf(() -> service.noShow(30))).isEqualTo("NOT_STARTED");
        assertThat(service.noShow(13).status()).isEqualTo(BookingStatus.NO_SHOW);         // L013, Thu 5 Mar, already started
        // a no-show frees neither: L015 (T2, R2, Thu 13:00) is a no-show in the export and its slot is still held
        assertThat(jdbc.sql("select count(*) from reservation where lesson_id = (select lesson_id from booking where id = 15)")
                .query(Long.class).single()).isGreaterThan(0);
    }

    @Test
    void movingChangesTheLessonAndWritesWhatItWasAndWhatItBecame() {
        BookingView moved = service.move(30, new MoveCommand(SUN, LocalTime.of(12, 0), null, null, "R2", "family asked"));
        assertThat(moved.day()).isEqualTo(SUN);
        assertThat(moved.roomId()).isEqualTo("R2");
        var changes = service.history(30);
        var change = changes.get(changes.size() - 1);
        assertThat(change.type()).isEqualTo(ChangeType.MOVED);
        assertThat(change.before()).containsEntry("day", "2026-03-07").containsEntry("start", "15:00").containsEntry("roomId", "R1");
        assertThat(change.after()).containsEntry("day", "2026-03-08").containsEntry("start", "12:00").containsEntry("roomId", "R2");
        assertThat(change.reason()).isEqualTo("family asked");
        // moving off Sat 15:00 freed it
        assertThat(service.create(lesson("Do Van Kien", "T1", "R1", SAT, "15:00", 60)).status()).isEqualTo(BookingStatus.BOOKED);
    }

    @Test
    void aChangeIsFlaggedAfterCutoffOnlyIfTheTutorWasAlreadySentThatDay() {
        // now = Fri 17:00. Saturday's schedule went out Fri 16:00; Sunday's goes out Sat 16:00.
        service.cancel(30, CancelledBy.TUTOR, "sick");                                    // Saturday lesson
        assertThat(lastChange(30).afterCutoff()).isTrue();
        BookingView sunday = service.create(lesson("Do Van Kien", "T1", "R1", SUN, "14:00", 60));
        assertThat(lastChange(sunday.id()).afterCutoff()).isFalse();
        service.cancel(sunday.id(), CancelledBy.FAMILY, null);
        assertThat(lastChange(sunday.id()).afterCutoff()).isFalse();
    }

    @Test
    void aMoveIntoAClashChangesNothing() {
        // L029 is T2/R2 Sat 11:00. Try to move it onto T1/R1 Sat 15:00 (L030's slot)
        assertThat(codeOf(() -> service.move(29, new MoveCommand(null, LocalTime.of(15, 0), null, "T1", "R1", null)))).isEqualTo("TUTOR_CLASH");
        BookingView still = service.get(29);
        assertThat(still.start()).isEqualTo(LocalTime.of(11, 0));
        assertThat(still.tutorId()).isEqualTo("T2");
        assertThat(service.history(29)).hasSize(1);                                       // just IMPORTED
        // and L029 still holds its own slot, so nobody else can take it
        assertThat(codeOf(() -> service.create(lesson("Do Van Kien", "T2", "R2", SAT, "11:00", 60)))).isEqualTo("TUTOR_CLASH");
    }

    @Test
    void movingARuleBreakingRowFromTheExportRepairsIt() {
        assertThat(service.get(32).legacyViolation()).isEqualTo("centre_closed");
        BookingView repaired = service.move(32, new MoveCommand(SUN, null, null, null, null, "Monday is closed"));
        assertThat(repaired.legacyViolation()).isNull();
        assertThat(repaired.day()).isEqualTo(SUN);
        assertThat(codeOf(() -> service.move(32, new MoveCommand(MON, null, null, null, null, null)))).isEqualTo("CENTRE_CLOSED");
    }

    @Test
    void movingWithNothingChangingIsABadRequest() {
        assertThatThrownBy(() -> service.move(30, new MoveCommand(SAT, LocalTime.of(15, 0), 60, "T1", "R1", null))).isInstanceOf(BadRequest.class);
    }

    // ---- the database is the backstop ---------------------------------------------------------------------------

    @Test
    void theDatabaseItselfRefusesADoubleBooking() {
        // L030 holds T1 on Sat 15:00. Bypass the service entirely and try to take the same slot.
        long lessonId = jdbc.sql("select lesson_id from booking where id = 30").query(Long.class).single();
        assertThatThrownBy(() -> jdbc.sql("""
                insert into reservation (resource_type, resource_id, day, slot_start, lesson_id)
                values ('TUTOR', 'T1', '2026-03-07', '15:30:00', ?)""").param(lessonId).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theDatabaseItselfRefusesAMondayLessonAndAThirtyMinuteLesson() {
        assertThatThrownBy(() -> jdbc.sql("insert into lesson (tutor_id, room_id, day, start_time, duration_min) values ('T1','R1','2026-03-16','10:00:00',60)").update())
                .hasMessageContaining("ck_lesson_closed_monday");
        assertThatThrownBy(() -> jdbc.sql("insert into lesson (tutor_id, room_id, day, start_time, duration_min) values ('T1','R1','2026-03-17','10:00:00',45)").update())
                .hasMessageContaining("ck_lesson_duration");
    }

    @Test
    void theChangeRecordCannotBeEditedOrDeleted() {
        assertThatThrownBy(() -> jdbc.sql("update booking_change set reason = 'edited'").update())
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.sql("delete from booking_change").update())
                .hasMessageContaining("append-only");
    }

    @Test
    void aCancelledBookingMustSayWhenAndByWhom() {
        assertThatThrownBy(() -> jdbc.sql("update booking set status = 'CANCELLED' where id = 30").update())
                .hasMessageContaining("ck_booking_cancel_fields");
    }

    @Test
    void twoPeopleBookingTheSameSlotAtOnceGetExactlyOneLesson() throws Exception {
        int people = 8;
        ExecutorService pool = Executors.newFixedThreadPool(people);
        List<Callable<String>> tries = new ArrayList<>();
        for (int i = 0; i < people; i++) {
            int n = i;
            tries.add(() -> {
                try {
                    service.create(lesson("Racer " + n, "T3", "R" + (n % 6 + 1), WED, "10:00", 60));
                    return "ok";
                } catch (RuleViolation v) {
                    return v.getCode();
                }
            });
        }
        List<String> results = new ArrayList<>();
        for (Future<String> f : pool.invokeAll(tries)) results.add(f.get());
        pool.shutdown();
        assertThat(results.stream().filter("ok"::equals)).hasSize(1);
        assertThat(results.stream().filter(r -> !r.equals("ok"))).allMatch(r -> r.equals("TUTOR_CLASH") || r.equals("ROOM_CLASH"));
    }

    private BookingView.Change lastChange(long id) {
        var all = service.history(id);
        return all.get(all.size() - 1);
    }
}
