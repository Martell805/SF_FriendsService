package ru.vovandiya.friends;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import ru.vovandiya.friends.db.Database;
import ru.vovandiya.friends.db.Friendships;
import ru.vovandiya.friends.db.Referral;
import ru.vovandiya.friends.db.Referrals;
import ru.vovandiya.friends.db.User;
import ru.vovandiya.friends.db.UserSummary;
import ru.vovandiya.friends.db.Users;
import ru.vovandiya.friends.web.WebServer;

@EnabledIfEnvironmentVariable(named = "FRIENDS_DB_TEST", matches = "(?i)true")
class RegistrationApiTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    private final Database database = Database.fromEnvironment();
    private WebServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = startNewServer();
    }

    @AfterEach
    void stopServer() {
        server.close();
    }

    @Test
    void registersUserPersistsProfileAndRejectsDuplicateLogin() throws Exception {
        String login = TestDatabase.newLogin();
        try {
            HttpResponse<String> registration = register("{\"login\": \"" + login + "\"}");
            assertEquals(200, registration.statusCode());
            JsonNode created = JSON.readTree(registration.body());
            long userId = created.get("id").asLong();
            String referralCode = created.get("referralCode").asText();
            assertTrue(userId > 0);
            assertEquals(login, created.get("login").asText());
            assertTrue(referralCode.matches("[A-Z0-9]{8}"));
            assertFalse(created.has("inviterId"));
            assertEquals(1, TestDatabase.countUsers(database, login));

            User stored = database.transaction(connection -> new Users(connection).findById(userId)).orElseThrow();
            assertEquals(new User(userId, login, referralCode), stored);
            assertTrue(database.transaction(
                    connection -> new Users(connection).findByReferralCode(referralCode)).isPresent());

            HttpResponse<String> profile = send("GET", "/users/me", null, Long.toString(userId));
            assertEquals(200, profile.statusCode());
            assertEquals(created, JSON.readTree(profile.body()));

            HttpResponse<String> invitees = send("GET", "/users/me/invitees", null, Long.toString(userId));
            assertEquals(200, invitees.statusCode());
            JsonNode inviteesBody = JSON.readTree(invitees.body());
            assertEquals(0, inviteesBody.get("count").asInt());
            assertEquals(0, inviteesBody.get("invitees").size());

            assertError(register("{\"login\": \"" + login + "\"}"), 409, "login_taken");
            assertError(register("{\"login\": \"" + login + "\"}"), 409, "login_taken");
            assertEquals(1, TestDatabase.countUsers(database, login));
            assertEquals(created, JSON.readTree(send("GET", "/users/me", null, Long.toString(userId)).body()));
        } finally {
            TestDatabase.deleteUsers(database, login);
        }
    }
    @Test
    void registersInviteeByCodeAndKeepsInviterRecordUnchanged() throws Exception {
        String inviterLogin = TestDatabase.newLogin();
        String inviteeLogin = TestDatabase.newLogin();
        try {
            JsonNode inviter = JSON.readTree(register("{\"login\": \"" + inviterLogin + "\"}").body());
            long inviterId = inviter.get("id").asLong();
            String inviterCode = inviter.get("referralCode").asText();

            HttpResponse<String> registration = register(
                    "{\"login\": \"" + inviteeLogin + "\", \"referralCode\": \"" + inviterCode + "\"}");
            assertEquals(200, registration.statusCode());
            JsonNode invitee = JSON.readTree(registration.body());
            long inviteeId = invitee.get("id").asLong();
            assertEquals(inviteeLogin, invitee.get("login").asText());
            assertEquals(inviterId, invitee.get("inviterId").asLong());
            assertNotEquals(inviterCode, invitee.get("referralCode").asText());
            assertTrue(invitee.get("referralCode").asText().matches("[A-Z0-9]{8}"));

            Referral referral = database.transaction(
                    connection -> new Referrals(connection).findByInvitee(inviteeId)).orElseThrow();
            assertEquals(new Referral(inviterId, inviteeId), referral);
            boolean friends = database.transaction(
                    connection -> new Friendships(connection).exists(inviterId, inviteeId));
            assertFalse(friends);
            assertEquals(inviter, JSON.readTree(send("GET", "/users/me", null, Long.toString(inviterId)).body()));
            assertEquals(List.of(new UserSummary(inviteeId, inviteeLogin)),
                    database.transaction(connection -> new Referrals(connection).listInvitees(inviterId)));

            HttpResponse<String> invitees = send("GET", "/users/me/invitees", null, Long.toString(inviterId));
            assertEquals(200, invitees.statusCode());
            JsonNode inviteesBody = JSON.readTree(invitees.body());
            assertEquals(1, inviteesBody.get("count").asInt());
            assertEquals(1, inviteesBody.get("invitees").size());
            assertEquals(inviteeId, inviteesBody.get("invitees").get(0).get("id").asLong());
            assertEquals(inviteeLogin, inviteesBody.get("invitees").get(0).get("login").asText());

            HttpResponse<String> inviteeInvitees = send("GET", "/users/me/invitees", null, Long.toString(inviteeId));
            assertEquals(200, inviteeInvitees.statusCode());
            assertEquals(0, JSON.readTree(inviteeInvitees.body()).get("count").asInt());

            assertError(register("{\"login\": \"" + inviteeLogin + "\", \"referralCode\": \"" + inviterCode + "\"}"),
                    409, "login_taken");
            assertEquals(List.of(new UserSummary(inviteeId, inviteeLogin)),
                    database.transaction(connection -> new Referrals(connection).listInvitees(inviterId)));
            assertEquals(inviter, JSON.readTree(send("GET", "/users/me", null, Long.toString(inviterId)).body()));
        } finally {
            TestDatabase.deleteUsers(database, inviteeLogin, inviterLogin);
        }
    }

    @Test
    void rejectsTakenLoginBeforeUnknownReferralCode() throws Exception {
        String login = TestDatabase.newLogin();
        String unknownCode = TestDatabase.newCode();
        try {
            register("{\"login\": \"" + login + "\"}");
            String payload = "{\"login\": \"" + login + "\", \"referralCode\": \"" + unknownCode + "\"}";
            assertError(register(payload), 409, "login_taken");
            assertEquals(1, TestDatabase.countUsers(database, login));
            assertTrue(database.transaction(
                    connection -> new Users(connection).findByReferralCode(unknownCode)).isEmpty());
        } finally {
            TestDatabase.deleteUsers(database, login);
        }
    }

    @Test
    void rejectsUnknownReferralCodeWithoutCreatingRecords() throws Exception {
        String login = TestDatabase.newLogin();
        String unknownCode = TestDatabase.newCode();
        try {
            String payload = "{\"login\": \"" + login + "\", \"referralCode\": \"" + unknownCode + "\"}";
            assertError(register(payload), 400, "unknown_referral_code");
            assertEquals(0, TestDatabase.countUsers(database, login));
            assertTrue(database.transaction(
                    connection -> new Users(connection).findByReferralCode(unknownCode)).isEmpty());

            assertError(register(payload), 400, "unknown_referral_code");
            assertEquals(0, TestDatabase.countUsers(database, login));
        } finally {
            TestDatabase.deleteUsers(database, login);
        }
    }

    @Test
    void rejectsProtectedRoutesForMissingOrUnknownUser() throws Exception {
        String unknownId = Long.toString(Long.MAX_VALUE);

        assertError(send("GET", "/users/me", null, null), 401, "unauthorized");
        assertError(send("GET", "/users/me", null, unknownId), 401, "unauthorized");
        assertError(send("GET", "/users/me/invitees", null, null), 401, "unauthorized");
        assertError(send("GET", "/users/me/invitees", null, unknownId), 401, "unauthorized");
    }

    @Test
    void servesProfileAfterServerRestart() throws Exception {
        String login = TestDatabase.newLogin();
        try {
            String payload = "{\"login\": \"" + login + "\"}";
            JsonNode created = JSON.readTree(register(payload).body());
            long userId = created.get("id").asLong();

            server.close();
            server = startNewServer();

            HttpResponse<String> profile = send("GET", "/users/me", null, Long.toString(userId));
            assertEquals(200, profile.statusCode());
            assertEquals(created, JSON.readTree(profile.body()));
            assertError(register(payload), 409, "login_taken");
            assertEquals(1, TestDatabase.countUsers(database, login));
        } finally {
            TestDatabase.deleteUsers(database, login);
        }
    }

    private WebServer startNewServer() throws IOException {
        WebServer created = FriendsService.createServer(new InetSocketAddress("127.0.0.1", 0), database);
        created.start();
        return created;
    }

    private HttpResponse<String> register(String body) throws Exception {
        return send("POST", "/users", body, null);
    }

    private void assertError(HttpResponse<String> response, int status, String error) throws IOException {
        assertEquals(status, response.statusCode());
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
