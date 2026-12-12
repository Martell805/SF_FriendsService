package ru.vovandiya.friends.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

@EnabledIfEnvironmentVariable(named = "FRIENDS_DB_TEST", matches = "(?i)true")
class PostgresStoresTest {
    private final Database database = Database.fromEnvironment();

    @Test
    void persistsUserAcrossConnectionsAndAllowsRetryOnReferralCodeCollision() throws SQLException {
        String code = newCode();
        User user = database.transaction(connection -> new Users(connection).tryCreate(newLogin(), code).orElseThrow());
        try {
            database.transaction(connection -> {
                Users users = new Users(connection);
                assertEquals(user, users.findById(user.id()).orElseThrow());
                assertEquals(user, users.findByReferralCode(code).orElseThrow());
                assertTrue(users.tryCreate(newLogin(), code).isEmpty());
                assertEquals(user, users.findByReferralCode(code).orElseThrow());
                return null;
            });
        } finally {
            database.transaction(connection -> {
                try (PreparedStatement statement = connection.prepareStatement("DELETE FROM users WHERE id = ?")) {
                    statement.setLong(1, user.id());
                    statement.executeUpdate();
                }
                return null;
            });
        }
    }

    @Test
    void rollsBackRegistrationWhenInsertingReferralFails() throws SQLException {
        String code = newCode();
        SQLException failure = assertThrows(SQLException.class, () -> database.transaction(connection -> {
            User user = new Users(connection).tryCreate(newLogin(), code).orElseThrow();
            new Referrals(connection).add(new Referral(-1, user.id()));
            return null;
        }));

        assertEquals("23503", failure.getSQLState());
        assertTrue(database.transaction(connection -> new Users(connection).findByReferralCode(code)).isEmpty());
    }

    @Test
    void handlesFriendshipAndReferralIndependentlyAndKeepsClosedRequest() {
        assertThrows(DiscardFixture.class, () -> database.transaction(connection -> {
            Users users = new Users(connection);
            User inviter = createUser(users);
            User invitee = createUser(users);
            Referrals referrals = new Referrals(connection);
            Referral referral = new Referral(inviter.id(), invitee.id());
            referrals.add(referral);

            FriendRequests requests = new FriendRequests(connection);
            Friendships friends = new Friendships(connection);
            assertTrue(friends.listFriends(inviter.id()).isEmpty());

            FriendRequest request = requests.add(inviter.id(), invitee.id());
            assertEquals(RequestStatus.PENDING, request.status());
            assertEquals(List.of(request), requests.listPendingFor(invitee.id()));
            assertEquals(request, requests.findPendingBetween(invitee.id(), inviter.id()).orElseThrow());
            assertTrue(requests.decide(request.id(), inviter.id(), RequestStatus.ACCEPTED).isEmpty());
            assertEquals(RequestStatus.ACCEPTED,
                    requests.decide(request.id(), invitee.id(), RequestStatus.ACCEPTED).orElseThrow().status());
            assertTrue(friends.add(inviter.id(), invitee.id()));
            assertFalse(friends.add(invitee.id(), inviter.id()));
            assertEquals(List.of(new UserSummary(invitee.id(), invitee.login())), friends.listFriends(inviter.id()));
            assertEquals(List.of(new UserSummary(inviter.id(), inviter.login())), friends.listFriends(invitee.id()));

            assertTrue(friends.remove(invitee.id(), inviter.id()));
            assertFalse(friends.remove(inviter.id(), invitee.id()));
            assertTrue(requests.decide(request.id(), invitee.id(), RequestStatus.ACCEPTED).isEmpty());
            assertFalse(friends.exists(invitee.id(), inviter.id()));
            assertTrue(requests.listPendingFor(invitee.id()).isEmpty());
            assertEquals(RequestStatus.ACCEPTED, requests.findById(request.id()).orElseThrow().status());
            assertEquals(referral, referrals.findByInvitee(invitee.id()).orElseThrow());
            assertEquals(List.of(new UserSummary(invitee.id(), invitee.login())), referrals.listInvitees(inviter.id()));
            throw new DiscardFixture();
        }));
    }

    @Test
    void allowsNewRequestsAfterRejectionAndRejectsDuplicatePendingPairs() {
        SQLException failure = assertThrows(SQLException.class, () -> database.transaction(connection -> {
            Users users = new Users(connection);
            User sender = createUser(users);
            User recipient = createUser(users);
            FriendRequests requests = new FriendRequests(connection);
            FriendRequest original = requests.add(sender.id(), recipient.id());
            assertEquals(RequestStatus.REJECTED,
                    requests.decide(original.id(), recipient.id(), RequestStatus.REJECTED).orElseThrow().status());
            assertTrue(requests.findPendingBetween(sender.id(), recipient.id()).isEmpty());
            assertEquals(RequestStatus.PENDING, requests.add(sender.id(), recipient.id()).status());
            return requests.add(recipient.id(), sender.id());
        }));

        assertEquals("23505", failure.getSQLState());
    }

    private static User createUser(Users users) throws SQLException {
        return users.tryCreate(newLogin(), newCode()).orElseThrow();
    }

    private static String newLogin() {
        return "db-test-" + UUID.randomUUID();
    }

    private static String newCode() {
        return UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }

    private static final class DiscardFixture extends RuntimeException {
    }
}
