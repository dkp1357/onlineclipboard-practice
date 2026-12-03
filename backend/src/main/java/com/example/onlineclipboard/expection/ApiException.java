package com.example.onlineclipboard.expection;

import org.springframework.http.HttpStatus;

import java.util.LinkedHashMap;
import java.util.Map;

public class ApiException extends RuntimeException{
    private final HttpStatus status;
    private final String title;
    private final Map<String, Object> properties = new LinkedHashMap<>();
    private final Map<String, String> headers = new LinkedHashMap<>();

    public ApiException(HttpStatus status, String title, String detail) {
        super(detail);
        this.status = status;
        this.title = title;
    }

    public static ApiException badRequest(String detail) {
        return new ApiException(HttpStatus.BAD_REQUEST, "Bad Request", detail);
    }

    public static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "Not Found", "Clip not found or no longer available");
    }

    public static ApiException forbidden(String detail) {
        return new ApiException(HttpStatus.FORBIDDEN, "Forbidden", detail);
    }

    public static ApiException payloadTooLarge(String detail) {
        return new ApiException(HttpStatus.CONTENT_TOO_LARGE, "Payload Too Large", detail);
    }

    public static ApiException tooManyRequests(long retryAfterSeconds) {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Too Many Requests",
                "Rate limit exceeded")
                // TODO: is it x-retry-after ?
                .withHeader("Retry-After", Long.toString(Math.max(1, retryAfterSeconds)));
    }

    public static ApiException serviceUnavailable(String detail) {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Service Unavailable", detail);
    }

    public ApiException withProperty(String name, Object value) {
        this.properties.put(name, value);
        return this;
    }

    public ApiException withHeader(String name, String value) {
        this.headers.put(name, value);
        return this;
    }

    public HttpStatus getStatus() {
        return this.status;
    }

    public String getTitle() {
        return this.title;
    }

    public Map<String, Object> getProperties() {
        return this.properties;
    }

    public Map<String, String> getHeaders() {
        return this.headers;
    }
}
