package org.opendma.rest.server;

import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

public final class OpendmaProblem extends RuntimeException {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String TYPE_BASE = "https://opendma.org/problems/";
    private static final MediaType PROBLEM_JSON = MediaType.valueOf("application/problem+json");

    private final HttpStatus status;
    private final String type;
    private final String title;

    private OpendmaProblem(HttpStatus status, String type, String title, String detail) {
        super(detail);
        this.status = status;
        this.type = TYPE_BASE + type;
        this.title = title;
    }

    public static OpendmaProblem invalidRequest(String detail) {
        return new OpendmaProblem(HttpStatus.BAD_REQUEST, "invalid-request", "Invalid request", detail);
    }

    public static OpendmaProblem invalidContinuation() {
        return new OpendmaProblem(HttpStatus.BAD_REQUEST, "invalid-continuation-token",
                "Invalid continuation token", "The token cannot be applied to the requested object and property.");
    }

    static OpendmaProblem authenticationRequired() {
        return new OpendmaProblem(HttpStatus.UNAUTHORIZED, "authentication-required", "Authentication required", null);
    }

    static OpendmaProblem accessDenied() {
        return new OpendmaProblem(HttpStatus.FORBIDDEN, "access-denied", "Access denied", null);
    }

    public static OpendmaProblem notFound() {
        return new OpendmaProblem(HttpStatus.NOT_FOUND, "not-found", "Resource not found", null);
    }

    public static OpendmaProblem unsupportedMediaType() {
        return new OpendmaProblem(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "unsupported-media-type",
                "Unsupported media type", "Search requests must use application/json.");
    }

    public static OpendmaProblem querySyntax(String detail) {
        if (detail == null || detail.trim().isEmpty()) {
            detail = "OpenDMA rejected the query expression or query language.";
        }
        return new OpendmaProblem(HttpStatus.UNPROCESSABLE_ENTITY, "query-syntax", "Query syntax error", detail);
    }

    static OpendmaProblem serviceFailure() {
        return new OpendmaProblem(HttpStatus.INTERNAL_SERVER_ERROR, "service-failure", "OpenDMA service failure", null);
    }

    public ResponseEntity<byte[]> toResponse() {
        Map<String, Object> problem = new LinkedHashMap<>();
        problem.put("type", type);
        problem.put("title", title);
        problem.put("status", status.value());
        if (getMessage() != null) {
            problem.put("detail", getMessage());
        }
        // Spring MVC 4 negotiates against Accept before looking at preset Content-Type.
        // Its byte array converter can write the same problem body for binary clients.
        try {
            return ResponseEntity.status(status).contentType(PROBLEM_JSON).body(JSON.writeValueAsBytes(problem));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize OpenDMA problem", e);
        }
    }
}
