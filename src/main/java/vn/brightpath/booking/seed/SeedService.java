package vn.brightpath.booking.seed;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.brightpath.booking.service.CentreRules;
import vn.brightpath.booking.service.ReservationDao;
import vn.brightpath.booking.service.ReservationDao.Resource;

/**
 * Loads the spreadsheet export as it was, rule-breaks included. The importer does not repair anything:
 * a row that clashes is loaded, tagged with {@code lesson.legacy_violation}, and simply does not take the
 * slot it should never have had. New changes made through the API are held to the rules in full.
 */
@Service
public class SeedService {

    public record Result(int tutors, int bookings, Map<String, String> violations) {}

    private final JdbcClient jdbc;
    private final ReservationDao reservations;
    private final CentreRules rules;
    private final java.time.Clock clock;
    private final int maxLessonsPerDay;

    public SeedService(JdbcClient jdbc, ReservationDao reservations, CentreRules rules, java.time.Clock clock) {
        this.jdbc = jdbc;
        this.reservations = reservations;
        this.rules = rules;
        this.clock = clock;
        this.maxLessonsPerDay = rules.maxLessonsPerTutorPerDay();
    }

    public boolean isEmpty() {
        return jdbc.sql("select count(*) from booking").query(Integer.class).single() == 0;
    }

    @Transactional
    public Result load() {
        List<String[]> tutorRows = read("seed/tutors.csv", 4);
        for (String[] t : tutorRows) {
            jdbc.sql("insert into tutor (id, name, subject, phone) values (?, ?, ?, ?)").params((Object[]) t).update();
        }

        Instant importedAt = clock.instant();
        Map<String, Long> lessonByShape = new HashMap<>();
        Map<String, String> violations = new LinkedHashMap<>();
        int count = 0;

        for (String[] r : read("seed/lessons_export.csv", 10)) {
            long id = Long.parseLong(r[0].substring(1));
            LocalDate day = LocalDate.parse(r[1]);
            LocalTime start = LocalTime.parse(r[2]);
            int duration = Integer.parseInt(r[3]);
            String studentName = r[4], tutorId = r[5], roomId = r[6], status = r[7].toUpperCase();
            String note = r[9].isBlank() ? null : r[9];
            long studentId = studentId(studentName);
            boolean active = !status.equals("CANCELLED");

            String shape = String.join("|", tutorId, roomId, day.toString(), start.toString(), String.valueOf(duration));
            Long lessonId = active ? lessonByShape.get(shape) : null;   // an exam pair: same tutor, room and slot
            List<String> tags = new ArrayList<>();

            if (lessonId == null) {
                if (active) {
                    if (day.getDayOfWeek() == java.time.DayOfWeek.MONDAY) tags.add("centre_closed");
                    if (!reservations.isFree(Resource.TUTOR, tutorId, day, start, duration)) tags.add("tutor_clash");
                    if (!reservations.isFree(Resource.ROOM, roomId, day, start, duration)) tags.add("room_clash");
                    if (reservations.tutorLessonsOn(tutorId, day) >= maxLessonsPerDay) tags.add("tutor_daily_cap");
                } else if (day.getDayOfWeek() == java.time.DayOfWeek.MONDAY) {
                    tags.add("centre_closed");
                }
                jdbc.sql("""
                        insert into lesson (tutor_id, room_id, day, start_time, duration_min, legacy_violation)
                        values (?, ?, ?, ?, ?, ?)""")
                        .params(tutorId, roomId, day, start, duration, tags.isEmpty() ? null : String.join(",", tags))
                        .update();
                lessonId = lastId();
                if (active) {
                    lessonByShape.put(shape, lessonId);
                    if (!tags.contains("tutor_clash")) reservations.reserve(Resource.TUTOR, tutorId, day, start, duration, lessonId, null);
                    if (!tags.contains("room_clash")) reservations.reserve(Resource.ROOM, roomId, day, start, duration, lessonId, null);
                }
            }

            Instant cancelledAt = r[8].isBlank() ? null : OffsetDateTime.parse(r[8]).toInstant();
            String cancelledBy = !active ? (note != null && note.contains("tutor") ? "TUTOR" : note != null && note.contains("family") ? "FAMILY" : "CENTRE") : null;
            jdbc.sql("""
                    insert into booking (id, lesson_id, student_id, status, cancelled_at, cancelled_by, note, created_at)
                    values (?, ?, ?, ?, ?, ?, ?, ?)""")
                    .params(id, lessonId, studentId, status, cancelledAt, cancelledBy, note, importedAt).update();

            if (active) {
                if (reservations.isFree(Resource.STUDENT, String.valueOf(studentId), day, start, duration)) {
                    reservations.reserve(Resource.STUDENT, String.valueOf(studentId), day, start, duration, lessonId, id);
                } else {
                    tags.add("student_clash");
                    jdbc.sql("update lesson set legacy_violation = concat_ws(',', legacy_violation, 'student_clash') where id = ?")
                            .param(lessonId).update();
                }
            }
            if (!tags.isEmpty()) violations.put(r[0], String.join(",", tags));

            Map<String, Object> state = new LinkedHashMap<>();
            state.put("status", status);
            state.put("tutorId", tutorId);
            state.put("roomId", roomId);
            state.put("day", day.toString());
            state.put("start", start.toString());
            state.put("durationMin", duration);
            insertChange(id, "IMPORTED", importedAt, rules.afterCutoff(day, importedAt), null, null, state);
            if (!active) {
                Map<String, Object> after = new LinkedHashMap<>(state);
                after.put("cancelledBy", cancelledBy);
                insertChange(id, "CANCELLED", cancelledAt, rules.afterCutoff(day, cancelledAt), note, state, after);
            } else if (status.equals("NO_SHOW")) {
                insertChange(id, "NO_SHOW", importedAt, rules.afterCutoff(day, importedAt), null, state, state);
            }
            count++;
        }
        return new Result(tutorRows.size(), count, violations);
    }

    private void insertChange(long bookingId, String type, Instant at, boolean afterCutoff, String reason,
                              Map<String, Object> before, Map<String, Object> after) {
        jdbc.sql("""
                insert into booking_change (booking_id, change_type, changed_at, after_cutoff, reason, before_state, after_state)
                values (?, ?, ?, ?, ?, ?, ?)""")
                .params(bookingId, type, at, afterCutoff, reason, before == null ? null : json(before), json(after)).update();
    }

    private static String json(Map<String, Object> m) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(m);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private long lastId() {
        return jdbc.sql("select last_insert_id()").query(Long.class).single();
    }

    private long studentId(String name) {
        return jdbc.sql("select id from student where name = ?").param(name).query(Long.class).optional().orElseGet(() -> {
            jdbc.sql("insert into student (name) values (?)").param(name).update();
            return lastId();
        });
    }

    private static List<String[]> read(String path, int columns) {
        try (var in = new BufferedReader(new InputStreamReader(new ClassPathResource(path).getInputStream(), StandardCharsets.UTF_8))) {
            List<String[]> rows = new ArrayList<>();
            in.readLine();   // header
            for (String line; (line = in.readLine()) != null; ) {
                if (!line.isBlank()) rows.add(line.split(",", columns));
            }
            return rows;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
