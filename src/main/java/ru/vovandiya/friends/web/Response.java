package ru.vovandiya.friends.web;

import java.util.Objects;

public record Response(int status, String contentType, String body) {
    public Response {
        if (status < 200 || status > 599) {
            throw new IllegalArgumentException("Expected a final HTTP status between 200 and 599");
        }
        Objects.requireNonNull(contentType, "contentType");
        Objects.requireNonNull(body, "body");
    }

    public static Response text(int status, String body) {
        return new Response(status, "text/plain; charset=utf-8", body);
    }

    public static Response json(int status, String body) {
        return new Response(status, "application/json; charset=utf-8", body);
    }
}
