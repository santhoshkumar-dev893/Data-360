package com.c360.security;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;

/**
 * A request the API refuses: 401 (who are you?), 403 (not allowed), 404 (no such version), 409 (stale
 * revision), 422 (the configuration is not valid) or 429 (too often). It may carry extra problem
 * properties, such as the validation list of a 422.
 */
public class ApiAccessException extends RuntimeException {
    private final HttpStatus status;
    private final Map<String, Object> properties = new LinkedHashMap<>();

    public ApiAccessException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus status() { return status; }

    /** Extra properties for the ProblemDetail body. */
    public Map<String, Object> properties() { return properties; }

    public ApiAccessException withProperty(String name, Object value) {
        properties.put(name, value);
        return this;
    }

    public static ApiAccessException unauthorized(String m) { return new ApiAccessException(HttpStatus.UNAUTHORIZED, m); }
    public static ApiAccessException forbidden(String m) { return new ApiAccessException(HttpStatus.FORBIDDEN, m); }
    public static ApiAccessException tooMany(String m) { return new ApiAccessException(HttpStatus.TOO_MANY_REQUESTS, m); }
    public static ApiAccessException notFound(String m) { return new ApiAccessException(HttpStatus.NOT_FOUND, m); }
    public static ApiAccessException conflict(String m) { return new ApiAccessException(HttpStatus.CONFLICT, m); }
    public static ApiAccessException unprocessable(String m) { return new ApiAccessException(HttpStatus.UNPROCESSABLE_ENTITY, m); }
}
