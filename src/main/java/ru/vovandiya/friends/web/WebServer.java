package ru.vovandiya.friends.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

public final class WebServer implements AutoCloseable {
    private static final System.Logger LOGGER = System.getLogger(WebServer.class.getName());

    private final InetSocketAddress address;
    private final Map<String, Map<String, Handler>> routes = new HashMap<>();
    private HttpServer server;
    private boolean closed;

    public WebServer(InetSocketAddress address) {
        this.address = Objects.requireNonNull(address, "address");
    }

    public synchronized void route(String method, String path, Handler handler) {
        requireConfigurable();
        if (!path.startsWith("/") || !path.equals(URI.create(path).getRawPath())) {
            throw new IllegalArgumentException("Expected an absolute path without a query or fragment");
        }
        if (!method.matches("[!#$%&'*+.^_`|~0-9A-Za-z-]+")) {
            throw new IllegalArgumentException("Invalid HTTP method");
        }
        String normalizedMethod = method.toUpperCase(Locale.ROOT);
        Objects.requireNonNull(handler, "handler");
        Map<String, Handler> methods = routes.computeIfAbsent(path, ignored -> new TreeMap<>());
        if (methods.putIfAbsent(normalizedMethod, handler) != null) {
            throw new IllegalArgumentException("Route already registered: " + normalizedMethod + " " + path);
        }
    }

    public synchronized void start() throws IOException {
        requireConfigurable();
        server = HttpServer.create(address, 0);
        server.createContext("/", this::dispatch);
        server.start();
    }

    public synchronized int port() {
        if (server == null || closed) {
            throw new IllegalStateException("Server is not running");
        }
        return server.getAddress().getPort();
    }

    @Override
    public synchronized void close() {
        if (!closed && server != null) {
            server.stop(0);
        }
        closed = true;
    }

    private void requireConfigurable() {
        if (server != null || closed) {
            throw new IllegalStateException("Routes can only be configured before starting the server");
        }
    }

    private void dispatch(HttpExchange exchange) throws IOException {
        try (exchange) {
            Response response = resolve(exchange);
            byte[] body = response.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", response.contentType());
            if ("HEAD".equals(exchange.getRequestMethod()) || body.length == 0
                    || response.status() == 204 || response.status() == 205 || response.status() == 304) {
                exchange.sendResponseHeaders(response.status(), -1);
                return;
            }
            exchange.sendResponseHeaders(response.status(), body.length);
            exchange.getResponseBody().write(body);
        }
    }

    private Response resolve(HttpExchange exchange) {
        Map<String, Handler> methods = routes.get(exchange.getRequestURI().getRawPath());
        if (methods == null) {
            return Response.text(404, "Not Found");
        }
        Handler handler = methods.get(exchange.getRequestMethod());
        if (handler == null) {
            exchange.getResponseHeaders().set("Allow", String.join(", ", methods.keySet()));
            return Response.text(405, "Method Not Allowed");
        }
        try {
            return Objects.requireNonNull(handler.handle(new Request(exchange)), "response");
        } catch (IOException | RuntimeException exception) {
            LOGGER.log(System.Logger.Level.ERROR, "Request handler failed", exception);
            return Response.text(500, "Internal Server Error");
        }
    }
}
