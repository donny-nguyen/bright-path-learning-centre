package vn.brightpath.booking.service;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.Map;
import org.springframework.stereotype.Component;
import vn.brightpath.booking.config.CentreProperties;

/** The rules that need the clock or configuration, so they live in code rather than in the schema. */
@Component
public class CentreRules {

    private final CentreProperties props;

    public CentreRules(CentreProperties props) {
        this.props = props;
    }

    public int maxLessonsPerTutorPerDay() { return props.maxLessonsPerTutorPerDay(); }

    /** The slot must be a valid lesson time. (Monday and the 60/90 length are also CHECK constraints; checked here first for a readable error.) */
    public void checkSlot(LocalDate day, LocalTime start, int durationMin) {
        if (day.getDayOfWeek() == DayOfWeek.MONDAY) {
            throw new RuleViolation("CENTRE_CLOSED", "The centre is closed on Mondays.", Map.of("day", day.toString()));
        }
        if (durationMin != 60 && durationMin != 90) {
            throw new RuleViolation("BAD_DURATION", "Lessons are 60 or 90 minutes.", Map.of("durationMin", durationMin));
        }
        if (start.getMinute() % 30 != 0 || start.getSecond() != 0) {
            throw new RuleViolation("BAD_START", "Lessons start on the hour or half hour.", Map.of("start", start.toString()));
        }
        LocalTime end = start.plusMinutes(durationMin);
        if (end.isBefore(start) || start.isBefore(props.openingStart()) || end.isAfter(props.openingEnd())) {
            throw new RuleViolation("OUTSIDE_HOURS",
                    "Lessons must fall between " + props.openingStart() + " and " + props.openingEnd() + ".",
                    Map.of("start", start.toString(), "end", end.toString()));
        }
    }

    public Instant startOf(LocalDate day, LocalTime start) {
        return ZonedDateTime.of(day, start, props.zone()).toInstant();
    }

    /** Tomorrow's schedule is final at 16:00 today: a day's schedule is "published" at 16:00 the day before. */
    public Instant publishedAt(LocalDate lessonDay) {
        return ZonedDateTime.of(lessonDay.minusDays(1), props.cutoffTime(), props.zone()).toInstant();
    }

    /** True if the tutor has already been sent that day's schedule, so a change to it must be shown as a change. */
    public boolean afterCutoff(LocalDate lessonDay, Instant now) {
        return !now.isBefore(publishedAt(lessonDay));
    }
}
