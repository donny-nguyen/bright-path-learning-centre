package vn.brightpath.booking.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * One row per change to a booking, append-only (the database refuses UPDATE and DELETE).
 * {@code afterCutoff} says the tutor had already been sent the schedule for the day this change touches,
 * so the tutor must be told about it as a change.
 */
@Entity
@Table(name = "booking_change")
public class BookingChange {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long bookingId;
    @Enumerated(EnumType.STRING)
    private ChangeType changeType;
    private Instant changedAt;
    private boolean afterCutoff;
    private String reason;
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> beforeState;
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> afterState;

    protected BookingChange() {}

    public BookingChange(Long bookingId, ChangeType changeType, Instant changedAt, boolean afterCutoff,
                         String reason, Map<String, Object> beforeState, Map<String, Object> afterState) {
        this.bookingId = bookingId;
        this.changeType = changeType;
        this.changedAt = changedAt;
        this.afterCutoff = afterCutoff;
        this.reason = reason;
        this.beforeState = beforeState;
        this.afterState = afterState;
    }

    public Long getId() { return id; }
    public Long getBookingId() { return bookingId; }
    public ChangeType getChangeType() { return changeType; }
    public Instant getChangedAt() { return changedAt; }
    public boolean isAfterCutoff() { return afterCutoff; }
    public String getReason() { return reason; }
    public Map<String, Object> getBeforeState() { return beforeState; }
    public Map<String, Object> getAfterState() { return afterState; }
}
