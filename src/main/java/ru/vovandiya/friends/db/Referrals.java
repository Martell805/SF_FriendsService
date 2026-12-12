package ru.vovandiya.friends.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class Referrals {
    private final Connection connection;

    public Referrals(Connection connection) {
        this.connection = connection;
    }

    public void add(Referral referral) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO referrals (inviter_id, invitee_id) VALUES (?, ?)")) {
            statement.setLong(1, referral.inviterId());
            statement.setLong(2, referral.inviteeId());
            statement.executeUpdate();
        }
    }

    public Optional<Referral> findByInvitee(long inviteeId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT inviter_id FROM referrals WHERE invitee_id = ?")) {
            statement.setLong(1, inviteeId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? Optional.of(new Referral(result.getLong("inviter_id"), inviteeId))
                        : Optional.empty();
            }
        }
    }

    public List<UserSummary> listInvitees(long inviterId) throws SQLException {
        String sql = """
                SELECT users.id, users.login
                FROM referrals JOIN users ON users.id = referrals.invitee_id
                WHERE referrals.inviter_id = ? ORDER BY users.id
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, inviterId);
            try (ResultSet result = statement.executeQuery()) {
                List<UserSummary> invitees = new ArrayList<>();
                while (result.next()) {
                    invitees.add(new UserSummary(result.getLong("id"), result.getString("login")));
                }
                return List.copyOf(invitees);
            }
        }
    }
}
