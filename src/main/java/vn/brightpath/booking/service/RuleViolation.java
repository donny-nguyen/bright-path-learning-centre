package vn.brightpath.booking.service;

import java.util.Map;

/** A request that breaks one of the centre's rules. Becomes HTTP 409 with a code a person can act on. */
public class RuleViolation extends RuntimeException {
    private final String code;
    private final Map<String, Object> details;

    public RuleViolation(String code, String message, Map<String, Object> details) {
        super(message);
        this.code = code;
        this.details = details;
    }

    public RuleViolation(String code, String message) {
        this(code, message, Map.of());
    }

    public String getCode() { return code; }
    public Map<String, Object> getDetails() { return details; }
}
