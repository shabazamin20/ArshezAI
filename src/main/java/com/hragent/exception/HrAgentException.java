package com.hragent.exception;

import org.springframework.http.HttpStatus;

/**
 * Base application exception. Carry an HTTP status so the global handler
 * can map it directly to the correct response code without a big if-chain.
 */
public class HrAgentException extends RuntimeException {

    private final HttpStatus status;

    public HrAgentException(String message, HttpStatus status) {
        super(message);
        this.status = status;
    }

    public HrAgentException(String message) {
        this(message, HttpStatus.INTERNAL_SERVER_ERROR);
    }

    public HttpStatus getStatus() {
        return status;
    }

    // ── convenience factories ────────────────────────────────────────────────

    public static HrAgentException notFound(String entity, Long id) {
        return new HrAgentException(entity + " not found: id=" + id, HttpStatus.NOT_FOUND);
    }

    public static HrAgentException notFound(String message) {
        return new HrAgentException(message, HttpStatus.NOT_FOUND);
    }

    public static HrAgentException badRequest(String message) {
        return new HrAgentException(message, HttpStatus.BAD_REQUEST);
    }

    public static HrAgentException conflict(String message) {
        return new HrAgentException(message, HttpStatus.CONFLICT);
    }
}
