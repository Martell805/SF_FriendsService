package ru.vovandiya.friends;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import ru.vovandiya.friends.db.Database;
import ru.vovandiya.friends.web.WebServer;

class FriendsServiceTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    private WebServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void servesHealthCheck() throws Exception {
        start();

        HttpResponse<String> response = send("GET", "/health", null, null);

        assertEquals(200, response.statusCode());
        assertEquals("OK", response.body());
    }

    @Test
    void rejectsRegistrationPayloadsWithoutTouchingDatabase() throws Exception {
        start();

        assertError(send("POST", "/users", "{", null), 400, "invalid_json");
        assertError(send("POST", "/users", "[]", null), 400, "invalid_json");
        assertError(send("POST", "/users", "{}", null), 400, "invalid_login");
        assertError(send("POST", "/users", "{\"login\": 5}", null), 400, "invalid_login");
        assertError(send("POST", "/users", "{\"login\": \"   \"}", null), 400, "invalid_login");
        assertError(send("POST", "/users", "{\"login\": \"alice\", \"referralCode\": 5}", null),
                400, "invalid_referral_code");
        assertError(send("POST", "/users", "{\"login\": \"alice\", \"referralCode\": \"   \"}", null),
                400, "invalid_referral_code");
    }

    @Test
    void requiresUserIdHeaderForProtectedRoutesWithoutTouchingDatabase() throws Exception {
        start();

        assertError(send("GET", "/users/me", null, null), 401, "unauthorized");
        assertError(send("GET", "/users/me", null, "abc"), 401, "unauthorized");
        assertError(send("GET", "/users/me/invitees", null, null), 401, "unauthorized");
        assertError(send("GET", "/users/me/invitees", null, "12.5"), 401, "unauthorized");
    }

    @Test
    void reportsMissingRoutesAndUnsupportedMethods() throws Exception {
        start();

        assertEquals(404, send("GET", "/users/other", null, null).statusCode());
        HttpResponse<String> response = send("DELETE", "/users", null, null);
        assertEquals(405, response.statusCode());
        assertEquals("POST", response.headers().firstValue("Allow").orElseThrow());
    }

    private void start() throws IOException {
        server = FriendsService.createServer(new InetSocketAddress("127.0.0.1", 0),
                new Database(new UnavailableDataSource()));
        server.start();
    }

    private void assertError(HttpResponse<String> response, int status, String error) throws IOException {
        assertEquals(status, response.statusCode());
        assertEquals("application/json; charset=utf-8",
                response.headers().firstValue("Content-Type").orElseThrow());
        JsonNode body = JSON.readTree(response.body());
        assertEquals(error, body.get("error").asText());
        assertFalse(body.get("message").asText().isBlank());
    }

    private HttpResponse<String> send(String method, String path, String body, String userId) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + server.port() + path))
                .timeout(Duration.ofSeconds(5))
                .method(method, body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        if (userId != null) {
            builder.header("X-User-Id", userId);
        }
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        }
    }
}
