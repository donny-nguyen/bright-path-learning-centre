package vn.brightpath.booking.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import vn.brightpath.booking.domain.Booking;
import vn.brightpath.booking.domain.BookingChange;
import vn.brightpath.booking.domain.BookingStatus;
import vn.brightpath.booking.domain.CancelledBy;
import vn.brightpath.booking.domain.ChangeType;

/** What the API returns for a booking. Plain values, so nothing lazy escapes the transaction. */
public record BookingView(
        long id, String ref, String student, String tutorId, String roomId,
        LocalDate day, LocalTime start, LocalTime end, int durationMin,
        BookingStatus status, Instant cancelledAt, CancelledBy cancelledBy, String cancelReason,
        String note, String legacyViolation, List<String> sharedWith) {

    static BookingView of(Booking b, List<String> sharedWith) {
        var l = b.getLesson();
        return new BookingView(b.getId(), b.getRef(), b.getStudent().getName(), l.getTutor().getId(), l.getRoom().getId(),
                l.getDay(), l.getStartTime(), l.getEndTime(), l.getDurationMin(),
                b.getStatus(), b.getCancelledAt(), b.getCancelledBy(), b.getCancelReason(),
                b.getNote(), l.getLegacyViolation(), sharedWith);
    }

    public record Change(long id, ChangeType type, Instant at, boolean afterCutoff, String reason,
                         java.util.Map<String, Object> before, java.util.Map<String, Object> after) {
        static Change of(BookingChange c) {
            return new Change(c.getId(), c.getChangeType(), c.getChangedAt(), c.isAfterCutoff(), c.getReason(),
                    c.getBeforeState(), c.getAfterState());
        }
    }
}
