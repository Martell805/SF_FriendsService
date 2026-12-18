package ru.vovandiya.friends;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;
import java.util.UUID;
import ru.vovandiya.friends.db.Database;

public final class TestDatabase {
    private TestDatabase() {
    }

    public static String newLogin() {
        return "test-" + UUID.randomUUID();
    }

    public static String newCode() {
        return UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }

    public static void deleteUsers(Database database, String... logins) throws SQLException {
        database.transaction(connection -> {
            for (String login : logins) {
                String deleteReferralsSql = """
                        DELETE FROM referrals
                        WHERE invitee_id IN (SELECT id FROM users WHERE login = ?)
                           OR inviter_id IN (SELECT id FROM users WHERE login = ?)
                        """;
                try (PreparedStatement statement = connection.prepareStatement(deleteReferralsSql)) {
                    statement.setString(1, login);
                    statement.setString(2, login);
                    statement.executeUpdate();
                }
                try (PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM users WHERE login = ?")) {
                    statement.setString(1, login);
                    statement.executeUpdate();
                }
            }
            return null;
        });
    }

    public static int countUsers(Database database, String login) throws SQLException {
        return database.transaction(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT count(*) FROM users WHERE login = ?")) {
                statement.setString(1, login);
                try (ResultSet result = statement.executeQuery()) {
                    result.next();
                    return result.getInt(1);
                }
            }
        });
    }
}
