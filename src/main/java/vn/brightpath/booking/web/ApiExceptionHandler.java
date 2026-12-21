package vn.brightpath.booking.web;

import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import vn.brightpath.booking.service.BadRequest;
import vn.brightpath.booking.service.NotFound;
import vn.brightpath.booking.service.RuleViolation;

@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(RuleViolation.class)
    ResponseEntity<ApiError> rule(RuleViolation e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiError.of(e.getCode(), e.getMessage(), e.getDetails()));
    }

    @ExceptionHandler(NotFound.class)
    ResponseEntity<ApiError> notFound(NotFound e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiError.of("NOT_FOUND", e.getMessage(), Map.of()));
    }

    @ExceptionHandler(BadRequest.class)
    ResponseEntity<ApiError> badRequest(BadRequest e) {
        return ResponseEntity.badRequest().body(ApiError.of("BAD_REQUEST", e.getMessage(), Map.of()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<ApiError> unreadable(Exception e) {
        return ResponseEntity.badRequest().body(ApiError.of("BAD_REQUEST",
                "The request could not be read: check field names, dates (YYYY-MM-DD) and times (HH:mm).", Map.of()));
    }

    /** MySQL reports a failed CHECK constraint (error 3819) as an uncategorised SQL error. Anything else is a real fault. */
    @ExceptionHandler(UncategorizedSQLException.class)
    ResponseEntity<ApiError> check(UncategorizedSQLException e) {
        if (e.getSQLException() != null && e.getSQLException().getErrorCode() == 3819) {
            log.warn("A CHECK constraint refused a change", e);
            return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiError.of("CONSTRAINT",
                    "The database refused this change because it breaks a centre rule.", Map.of()));
        }
        throw e;
    }

    /** A database constraint refused something the service did not foresee. The database is the backstop; say so plainly. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ApiError> constraint(DataIntegrityViolationException e) {
        log.warn("Constraint refused a change", e);
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiError.of("CONSTRAINT",
                "The database refused this change; someone may have just booked the same slot. Reload and try again.", Map.of()));
    }
}
