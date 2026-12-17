package ru.vovandiya.friends;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import ru.vovandiya.friends.db.Database;
import ru.vovandiya.friends.db.FriendRequest;
import ru.vovandiya.friends.db.FriendRequests;
import ru.vovandiya.friends.db.Friendships;
import ru.vovandiya.friends.db.Referral;
import ru.vovandiya.friends.db.Referrals;
import ru.vovandiya.friends.db.RequestStatus;
import ru.vovandiya.friends.web.WebServer;

class FriendRequestApiTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String REQUESTS = "/friend-requests";
    private static final String INCOMING = REQUESTS + "/incoming";
    private static final String ACCEPT = REQUESTS + "/accept";
    private static final String REJECT = REQUESTS + "/reject";

    private final Database database = Database.fromEnvironment();
    private final HttpClient client = HttpClient.newHttpClient();
    private final WebServer server = FriendsService.createServer(new InetSocketAddress("127.0.0.1", 0), database);

    @BeforeEach
    void start() throws IOException {
        server.start();
    }

    @AfterEach
    void stop() {
        client.close();
        server.close();
    }

    @Test
    void requiresUserIdOnEveryRoute() throws Exception {
        for (String path : List.of(REQUESTS, INCOMING, ACCEPT, REJECT)) {
            String body = path.equals(INCOMING) ? null : "{}";
            assertError(call(null, path, body, 401), "unauthorized");
            assertError(call("bad-id", path, body, 401), "unauthorized");
        }
    }

    @Nested
    @EnabledIfEnvironmentVariable(named = "FRIENDS_DB_TEST", matches = "(?i)true")
    class WithPostgres {
        private final String senderLogin = TestDatabase.newLogin();
        private final String recipientLogin = TestDatabase.newLogin();
        private final String otherLogin = TestDatabase.newLogin();
        private long sender;
        private long recipient;
        private long other;

        @BeforeEach
        void registerUsers() throws Exception {
            JsonNode inviter = register(senderLogin, null);
            sender = inviter.get("id").asLong();
            JsonNode invitee = register(recipientLogin, inviter.get("referralCode").asText());
            assertEquals(sender, invitee.get("inviterId").asLong());
            recipient = invitee.get("id").asLong();
            other = register(otherLogin, null).get("id").asLong();
        }

        @AfterEach
        void deleteTestData() throws SQLException {
            database.transaction(connection -> {
                for (String sql : List.of("DELETE FROM friendships WHERE user_low IN (?, ?, ?)",
                        "DELETE FROM friend_requests WHERE sender_id IN (?, ?, ?)")) {
                    try (PreparedStatement statement = connection.prepareStatement(sql)) {
                        statement.setLong(1, sender);
                        statement.setLong(2, recipient);
                        statement.setLong(3, other);
                        statement.executeUpdate();
                    }
                }
                return null;
            });
            TestDatabase.deleteUsers(database, senderLogin, recipientLogin, otherLogin);
        }

        @Test
        void rejectsMalformedBodiesAndInvalidIds() throws Exception {
            String actor = Long.toString(sender);
            for (String body : List.of("", "{", "{}", "[]", "{\"recipientId\":2}{}", " ".repeat(1025),
                    "{\"recipientId\":2,\"senderId\":1}", "{\"recipientId\":2,\"recipientId\":3}")) {
                assertError(call(actor, REQUESTS, body, 400), "invalid_json");
            }
            for (String value : List.of("null", "0", "-1", "\"2\"", "1.5", "9223372036854775808")) {
                assertError(call(actor, REQUESTS, "{\"recipientId\":" + value + "}", 400), "invalid_id");
            }
            assertError(call(actor, ACCEPT, "{\"recipientId\":2}", 400), "invalid_json");
            assertError(call(actor, REJECT, "{\"requestId\":-1}", 400), "invalid_id");
            assertIncoming(recipient);
        }

        @Test
        void returnsSamePendingRequestAndListsOnlyOwnIncoming() throws Exception {
            JsonNode first = send(sender, recipient, 200);
            long id = first.get("id").asLong();
            assertEquals(sender, first.get("senderId").asLong());
            assertEquals(recipient, first.get("recipientId").asLong());
            assertEquals("pending", first.get("status").asText());
            assertEquals(first, send(sender, recipient, 200));
            assertError(send(recipient, sender, 409), "incoming_request_exists");
            send(sender, other, 200);
            JsonNode second = send(other, recipient, 200);
            assertIncoming(recipient, first, second);
            assertIncoming(sender);
            assertState(id, RequestStatus.PENDING, false);
        }

        @Test
        void rejectsUnknownUsersSelfRequestsAndMissingObjects() throws Exception {
            assertError(call(Long.toString(Long.MAX_VALUE), INCOMING, null, 401), "unauthorized");
            assertError(send(Long.MAX_VALUE, recipient, 401), "unauthorized");
            assertError(send(sender, sender, 400), "self_request");
            assertError(send(sender, Long.MAX_VALUE, 404), "recipient_not_found");
            assertError(decide(recipient, Long.MAX_VALUE, ACCEPT, 404), "request_not_found");
            assertIncoming(recipient);
            assertIncoming(sender);
        }

        @Test
        void onlyRecipientCanDecideEvenWhenRepeatingADecision() throws Exception {
            long id = send(sender, recipient, 200).get("id").asLong();
            assertError(decide(sender, id, ACCEPT, 403), "not_recipient");
            assertError(decide(other, id, REJECT, 403), "not_recipient");
            assertState(id, RequestStatus.PENDING, false);
            JsonNode accepted = decide(recipient, id, ACCEPT, 200);
            assertEquals("accepted", accepted.get("status").asText());
            assertEquals(accepted, decide(recipient, id, ACCEPT, 200));
            assertError(decide(other, id, ACCEPT, 403), "not_recipient");
            assertError(decide(recipient, id, REJECT, 409), "decision_conflict");
            assertError(send(recipient, sender, 409), "already_friends");
            assertIncoming(recipient);
            assertState(id, RequestStatus.ACCEPTED, true);
        }

        @Test
        void keepsReferralAndDoesNotRestoreRemovedFriendshipOnRepeat() throws Exception {
            JsonNode before = call(Long.toString(sender), "/users/me/invitees", null, 200);
            assertEquals(1, before.get("count").asInt());
            assertEquals(recipient, before.get("invitees").get(0).get("id").asLong());
            long id = send(sender, recipient, 200).get("id").asLong();
            assertState(id, RequestStatus.PENDING, false);
            JsonNode accepted = decide(recipient, id, ACCEPT, 200);
            assertState(id, RequestStatus.ACCEPTED, true);
            database.transaction(connection -> new Friendships(connection).remove(sender, recipient));
            assertEquals(accepted, decide(recipient, id, ACCEPT, 200));
            assertState(id, RequestStatus.ACCEPTED, false);
            assertEquals(before, call(Long.toString(sender), "/users/me/invitees", null, 200));
        }

        @Test
        void rejectionAllowsNewRequestAndKeepsOldDecision() throws Exception {
            long id = send(sender, recipient, 200).get("id").asLong();
            JsonNode rejected = decide(recipient, id, REJECT, 200);
            assertEquals("rejected", rejected.get("status").asText());
            assertIncoming(recipient);
            JsonNode next = send(sender, recipient, 200);
            assertNotEquals(id, next.get("id").asLong());
            assertEquals(rejected, decide(recipient, id, REJECT, 200));
            assertError(decide(recipient, id, ACCEPT, 409), "decision_conflict");
            assertIncoming(recipient, next);
            assertState(id, RequestStatus.REJECTED, false);
        }

        private JsonNode register(String login, String code) throws Exception {
            ObjectNode body = JSON.createObjectNode().put("login", login);
            if (code != null) {
                body.put("referralCode", code);
            }
            return call(null, "/users", body.toString(), 200);
        }

        private void assertState(long id, RequestStatus status, boolean friends) throws SQLException {
            database.transaction(connection -> {
                FriendRequest stored = new FriendRequests(connection).findById(id).orElseThrow();
                assertEquals(new FriendRequest(id, sender, recipient, status), stored);
                assertEquals(friends, new Friendships(connection).exists(sender, recipient));
                Referral referral = new Referrals(connection).findByInvitee(recipient).orElseThrow();
                assertEquals(new Referral(sender, recipient), referral);
                return null;
            });
        }

        private JsonNode send(long from, long to, int status) throws Exception {
            return call(Long.toString(from), REQUESTS, "{\"recipientId\":" + to + "}", status);
        }

        private void assertIncoming(long userId, JsonNode... expected) throws Exception {
            JsonNode body = call(Long.toString(userId), INCOMING, null, 200);
            assertEquals(expected.length, body.get("count").asInt());
            assertTrue(body.get("requests").isArray());
            assertEquals(JSON.valueToTree(expected), body.get("requests"));
        }

        private JsonNode decide(long userId, long id, String path, int status) throws Exception {
            return call(Long.toString(userId), path, "{\"requestId\":" + id + "}", status);
        }
    }

    private void assertError(JsonNode body, String error) {
        assertEquals(error, body.get("error").asText());
        assertFalse(body.get("message").asText().isBlank());
    }

    private JsonNode call(String user, String path, String body, int expected) throws Exception {
        URI uri = URI.create("http://127.0.0.1:" + server.port() + path);
        HttpRequest.Builder request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5));
        if (user != null) {
            request.header("X-User-Id", user);
        }
        if (body != null) {
            request.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        }
        HttpResponse<String> response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(expected, response.statusCode(), response.body());
        assertEquals("application/json; charset=utf-8", response.headers().firstValue("Content-Type").orElseThrow());
        return JSON.readTree(response.body());
    }
}
