package ru.vovandiya.friends.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class WebServerTest {
    private final WebServer server = new WebServer(new InetSocketAddress("127.0.0.1", 0));

    @AfterEach
    void stopServer() {
        server.close();
    }

    @Test
    void dispatchesByMethodAndPathAndExposesRequestData() throws Exception {
        server.route("GET", "/messages", request -> Response.text(200, "list"));
        server.route("POST", "/messages", request -> {
            String body = new String(request.body().readAllBytes(), StandardCharsets.UTF_8);
            return Response.text(201, request.method() + " " + request.uri().getQuery()
                    + " " + request.header("X-Request-Id") + " " + body);
        });
        server.start();

        HttpResponse<String> get = send("GET", "/messages", "");
        HttpResponse<String> post = send("POST", "/messages?mode=echo", "Привет");

        assertEquals(200, get.statusCode());
        assertEquals("list", get.body());
        assertEquals(201, post.statusCode());
        assertEquals("POST mode=echo demo Привет", post.body());
        assertEquals("text/plain; charset=utf-8", post.headers().firstValue("Content-Type").orElseThrow());
    }

    @Test
    void distinguishesMissingPathsFromUnsupportedMethods() throws Exception {
        server.route("GET", "/messages", request -> Response.text(200, "list"));
        server.route("POST", "/messages", request -> Response.text(201, "created"));
        server.start();

        assertEquals(404, send("GET", "/messages/other", "").statusCode());
        HttpResponse<String> response = send("DELETE", "/messages", "");
        assertEquals(405, response.statusCode());
        assertEquals("GET, POST", response.headers().firstValue("Allow").orElseThrow());
    }

    @Test
    void returnsGenericServerErrorWhenHandlerFails() throws Exception {
        server.route("GET", "/broken", request -> {
            throw new IOException("handler failure");
        });
        server.start();

        HttpResponse<String> response = send("GET", "/broken", "");

        assertEquals(500, response.statusCode());
        assertEquals("Internal Server Error", response.body());
    }

    @Test
    void omitsBodyForHeadAndNoContentResponses() throws Exception {
        server.route("HEAD", "/probe", request -> Response.text(200, "ignored"));
        server.route("DELETE", "/probe", request -> Response.text(204, "ignored"));
        server.start();

        HttpResponse<String> head = send("HEAD", "/probe", "");
        HttpResponse<String> noContent = send("DELETE", "/probe", "");

        assertEquals(200, head.statusCode());
        assertEquals("", head.body());
        assertEquals(204, noContent.statusCode());
        assertEquals("", noContent.body());
    }

    @Test
    void registersRoutesOnceAndOnlyBeforeStarting() throws IOException {
        server.route("GET", "/health", request -> Response.text(200, "OK"));

        assertThrows(IllegalArgumentException.class,
                () -> server.route("get", "/health", request -> Response.text(200, "duplicate")));
        assertThrows(IllegalArgumentException.class,
                () -> server.route("GET", "/health?verbose=true", request -> Response.text(200, "invalid")));

        server.start();

        assertThrows(IllegalStateException.class,
                () -> server.route("GET", "/late", request -> Response.text(200, "late")));
    }

    private HttpResponse<String> send(String method, String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + path))
                .timeout(Duration.ofSeconds(5))
                .header("X-Request-Id", "demo")
                .method(method, HttpRequest.BodyPublishers.ofString(body))
                .build();
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }
}
