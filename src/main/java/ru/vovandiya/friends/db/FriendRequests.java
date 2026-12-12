package ru.vovandiya.friends.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public final class FriendRequests {
    private final Connection connection;

    public FriendRequests(Connection connection) {
        this.connection = connection;
    }

    public FriendRequest add(long senderId, long recipientId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO friend_requests (sender_id, recipient_id) VALUES (?, ?)
                RETURNING id, sender_id, recipient_id, status
                """)) {
            statement.setLong(1, senderId);
            statement.setLong(2, recipientId);
            return readOne(statement).orElseThrow();
        }
    }

    public Optional<FriendRequest> findById(long id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, sender_id, recipient_id, status FROM friend_requests WHERE id = ?")) {
            statement.setLong(1, id);
            return readOne(statement);
        }
    }

    public Optional<FriendRequest> findPendingBetween(long first, long second) throws SQLException {
        Friendship pair = Friendship.between(first, second);
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT id, sender_id, recipient_id, status FROM friend_requests
                WHERE status = 'pending'
                  AND LEAST(sender_id, recipient_id) = ?
                  AND GREATEST(sender_id, recipient_id) = ?
                """)) {
            statement.setLong(1, pair.lowerUserId());
            statement.setLong(2, pair.higherUserId());
            return readOne(statement);
        }
    }

    public List<FriendRequest> listPendingFor(long recipientId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT id, sender_id, recipient_id, status FROM friend_requests
                WHERE recipient_id = ? AND status = 'pending' ORDER BY id
                """)) {
            statement.setLong(1, recipientId);
            try (ResultSet result = statement.executeQuery()) {
                List<FriendRequest> requests = new ArrayList<>();
                while (result.next()) {
                    requests.add(readRequest(result));
                }
                return List.copyOf(requests);
            }
        }
    }

    public Optional<FriendRequest> decide(long id, long recipientId, RequestStatus status) throws SQLException {
        if (status != RequestStatus.ACCEPTED && status != RequestStatus.REJECTED) {
            throw new IllegalArgumentException("Expected ACCEPTED or REJECTED");
        }
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE friend_requests SET status = ?
                WHERE id = ? AND recipient_id = ? AND status = 'pending'
                RETURNING id, sender_id, recipient_id, status
                """)) {
            statement.setString(1, status.name().toLowerCase(Locale.ROOT));
            statement.setLong(2, id);
            statement.setLong(3, recipientId);
            return readOne(statement);
        }
    }

    private static Optional<FriendRequest> readOne(PreparedStatement statement) throws SQLException {
        try (ResultSet result = statement.executeQuery()) {
            return result.next() ? Optional.of(readRequest(result)) : Optional.empty();
        }
    }

    private static FriendRequest readRequest(ResultSet result) throws SQLException {
        return new FriendRequest(result.getLong("id"), result.getLong("sender_id"), result.getLong("recipient_id"),
                RequestStatus.valueOf(result.getString("status").toUpperCase(Locale.ROOT)));
    }
}
