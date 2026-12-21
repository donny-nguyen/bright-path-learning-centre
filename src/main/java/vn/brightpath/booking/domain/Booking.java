package vn.brightpath.booking.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.time.Instant;

/** One student's place in a lesson. Never deleted: a cancelled booking keeps its row and its history. */
@Entity
public class Booking {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lesson_id")
    private Lesson lesson;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id")
    private Student student;
    @Enumerated(EnumType.STRING)
    private BookingStatus status;
    private Instant cancelledAt;
    @Enumerated(EnumType.STRING)
    private CancelledBy cancelledBy;
    private String cancelReason;
    private String note;
    private Instant createdAt;

    protected Booking() {}

    public Booking(Lesson lesson, Student student, String note, Instant createdAt) {
        this.lesson = lesson;
        this.student = student;
        this.note = note;
        this.createdAt = createdAt;
        this.status = BookingStatus.BOOKED;
    }

    public void cancel(CancelledBy by, String reason, Instant at) {
        this.status = BookingStatus.CANCELLED;
        this.cancelledBy = by;
        this.cancelReason = reason;
        this.cancelledAt = at;
    }

    public void markNoShow() { this.status = BookingStatus.NO_SHOW; }

    public void moveTo(Lesson lesson) { this.lesson = lesson; }

    public Long getId() { return id; }
    public Lesson getLesson() { return lesson; }
    public Student getStudent() { return student; }
    public BookingStatus getStatus() { return status; }
    public Instant getCancelledAt() { return cancelledAt; }
    public CancelledBy getCancelledBy() { return cancelledBy; }
    public String getCancelReason() { return cancelReason; }
    public String getNote() { return note; }
    public Instant getCreatedAt() { return createdAt; }

    /** The reference the centre already knows from the spreadsheet: L001, L034, ... */
    public String getRef() { return String.format("L%03d", id); }
}
