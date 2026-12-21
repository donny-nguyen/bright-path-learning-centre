package vn.brightpath.booking.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.time.LocalDate;
import java.time.LocalTime;

/** One tutor in one room for a stretch of time. Holds one booking, or two for an exam pair. */
@Entity
public class Lesson {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tutor_id")
    private Tutor tutor;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id")
    private Room room;
    private LocalDate day;
    private LocalTime startTime;
    private int durationMin;
    private String legacyViolation;

    protected Lesson() {}

    public Lesson(Tutor tutor, Room room, LocalDate day, LocalTime startTime, int durationMin) {
        this.tutor = tutor;
        this.room = room;
        this.day = day;
        this.startTime = startTime;
        this.durationMin = durationMin;
    }

    public void reschedule(Tutor tutor, Room room, LocalDate day, LocalTime startTime, int durationMin) {
        this.tutor = tutor;
        this.room = room;
        this.day = day;
        this.startTime = startTime;
        this.durationMin = durationMin;
        this.legacyViolation = null;   // a lesson that has been moved is a lesson that has been repaired
    }

    public Long getId() { return id; }
    public Tutor getTutor() { return tutor; }
    public Room getRoom() { return room; }
    public LocalDate getDay() { return day; }
    public LocalTime getStartTime() { return startTime; }
    public int getDurationMin() { return durationMin; }
    public LocalTime getEndTime() { return startTime.plusMinutes(durationMin); }
    public String getLegacyViolation() { return legacyViolation; }
}
