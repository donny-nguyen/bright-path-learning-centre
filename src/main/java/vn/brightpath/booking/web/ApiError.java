package vn.brightpath.booking.web;

import java.util.Map;

public record ApiError(Error error) {
    public record Error(String code, String message, Map<String, Object> details) {}

    static ApiError of(String code, String message, Map<String, Object> details) {
        return new ApiError(new Error(code, message, details));
    }
}
