package ru.vovandiya.friends.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

public final class Users {
    private final Connection connection;

    public Users(Connection connection) {
        this.connection = connection;
    }

    public Optional<User> tryCreate(String login, String referralCode) throws SQLException {
        String sql = """
                INSERT INTO users (login, referral_code) VALUES (?, ?)
                ON CONFLICT (referral_code) DO NOTHING
                RETURNING id, login, referral_code
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, login);
            statement.setString(2, referralCode);
            return readOne(statement);
        }
    }

    public Optional<User> findById(long id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, login, referral_code FROM users WHERE id = ?")) {
            statement.setLong(1, id);
            return readOne(statement);
        }
    }

    public Optional<User> findByLogin(String login) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, login, referral_code FROM users WHERE login = ?")) {
            statement.setString(1, login);
            return readOne(statement);
        }
    }

    public Optional<User> findByReferralCode(String code) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, login, referral_code FROM users WHERE referral_code = ?")) {
            statement.setString(1, code);
            return readOne(statement);
        }
    }

    private static Optional<User> readOne(PreparedStatement statement) throws SQLException {
        try (ResultSet result = statement.executeQuery()) {
            return result.next()
                    ? Optional.of(new User(result.getLong("id"), result.getString("login"),
                            result.getString("referral_code")))
                    : Optional.empty();
        }
    }
}
