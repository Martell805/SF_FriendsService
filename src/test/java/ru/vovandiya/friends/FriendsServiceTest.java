package ru.vovandiya.friends;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import ru.vovandiya.friends.web.WebServer;

class FriendsServiceTest {
    @Test
    void returnsGreeting() throws Exception {
        try (WebServer server = FriendsService.createServer(new InetSocketAddress("127.0.0.1", 0));
                HttpClient client = HttpClient.newHttpClient()) {
            server.start();
            URI uri = URI.create("http://127.0.0.1:" + server.port() + "/hello");
            HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5)).build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

            assertEquals(200, response.statusCode());
            assertEquals("Hello, Friends Service!", response.body());
        }
    }
}
