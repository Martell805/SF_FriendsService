package ru.vovandiya.friends.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public final class Friendships {
    private final Connection connection;

    public Friendships(Connection connection) {
        this.connection = connection;
    }

    public boolean add(long first, long second) throws SQLException {
        return update("""
                INSERT INTO friendships (user_low, user_high) VALUES (?, ?)
                ON CONFLICT (user_low, user_high) DO NOTHING
                """, first, second);
    }

    public boolean remove(long first, long second) throws SQLException {
        return update("DELETE FROM friendships WHERE user_low = ? AND user_high = ?", first, second);
    }

    public boolean exists(long first, long second) throws SQLException {
        Friendship pair = Friendship.between(first, second);
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM friendships WHERE user_low = ? AND user_high = ?")) {
            statement.setLong(1, pair.lowerUserId());
            statement.setLong(2, pair.higherUserId());
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    public List<UserSummary> listFriends(long userId) throws SQLException {
        String sql = """
                SELECT users.id, users.login
                FROM (
                    SELECT user_high AS friend_id FROM friendships WHERE user_low = ?
                    UNION ALL
                    SELECT user_low AS friend_id FROM friendships WHERE user_high = ?
                ) AS friends
                JOIN users ON users.id = friends.friend_id
                ORDER BY users.id
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, userId);
            statement.setLong(2, userId);
            try (ResultSet result = statement.executeQuery()) {
                List<UserSummary> friends = new ArrayList<>();
                while (result.next()) {
                    friends.add(new UserSummary(result.getLong("id"), result.getString("login")));
                }
                return List.copyOf(friends);
            }
        }
    }

    private boolean update(String sql, long first, long second) throws SQLException {
        Friendship pair = Friendship.between(first, second);
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, pair.lowerUserId());
            statement.setLong(2, pair.higherUserId());
            return statement.executeUpdate() == 1;
        }
    }
}
