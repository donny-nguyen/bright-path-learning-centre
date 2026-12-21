package vn.brightpath.booking.web;

import java.net.URI;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.brightpath.booking.domain.CancelledBy;
import vn.brightpath.booking.service.BookingService;
import vn.brightpath.booking.service.BookingService.CreateCommand;
import vn.brightpath.booking.service.BookingService.MoveCommand;
import vn.brightpath.booking.service.BookingView;

/** A booking is one student's place in a lesson, addressed by the reference the centre already uses (L001, or just 1). */
@RestController
@RequestMapping("/bookings")
public class BookingController {

    public record CreateRequest(String student, String tutorId, String roomId, LocalDate day, LocalTime start,
                                Integer durationMin, String pairWith, String note) {}

    public record MoveRequest(LocalDate day, LocalTime start, Integer durationMin, String tutorId, String roomId,
                              String reason) {}

    public record CancelRequest(CancelledBy cancelledBy, String reason) {}

    private final BookingService service;

    public BookingController(BookingService service) {
        this.service = service;
    }

    @PostMapping
    ResponseEntity<BookingView> create(@RequestBody CreateRequest r) {
        Long pairWith = r.pairWith() == null ? null : BookingService.parseRef(r.pairWith());
        BookingView created = service.create(new CreateCommand(r.student(), r.tutorId(), r.roomId(), r.day(),
                r.start(), r.durationMin(), pairWith, r.note()));
        return ResponseEntity.created(URI.create("/bookings/" + created.ref())).body(created);
    }

    @PostMapping("/{ref}/move")
    BookingView move(@PathVariable String ref, @RequestBody MoveRequest r) {
        return service.move(BookingService.parseRef(ref),
                new MoveCommand(r.day(), r.start(), r.durationMin(), r.tutorId(), r.roomId(), r.reason()));
    }

    @PostMapping("/{ref}/cancel")
    BookingView cancel(@PathVariable String ref, @RequestBody CancelRequest r) {
        return service.cancel(BookingService.parseRef(ref), r.cancelledBy(), r.reason());
    }

    @PostMapping("/{ref}/no-show")
    BookingView noShow(@PathVariable String ref) {
        return service.noShow(BookingService.parseRef(ref));
    }

    @GetMapping
    List<BookingView> list(@RequestParam(required = false) LocalDate day, @RequestParam(required = false) String tutorId) {
        return service.list(day, tutorId);
    }

    @GetMapping("/{ref}")
    BookingView get(@PathVariable String ref) {
        return service.get(BookingService.parseRef(ref));
    }

    @GetMapping("/{ref}/changes")
    List<BookingView.Change> changes(@PathVariable String ref) {
        return service.history(BookingService.parseRef(ref));
    }
}
