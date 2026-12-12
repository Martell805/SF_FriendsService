package ru.vovandiya.friends.web;

import com.sun.net.httpserver.HttpExchange;
import java.io.InputStream;
import java.net.URI;

public final class Request {
    private final HttpExchange exchange;

    Request(HttpExchange exchange) {
        this.exchange = exchange;
    }

    public String method() {
        return exchange.getRequestMethod();
    }

    public URI uri() {
        return exchange.getRequestURI();
    }

    public String header(String name) {
        return exchange.getRequestHeaders().getFirst(name);
    }

    public InputStream body() {
        return exchange.getRequestBody();
    }
}
