package ru.vovandiya.friends.db;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;
import javax.sql.DataSource;
import org.postgresql.ds.PGSimpleDataSource;

public final class Database {
    private final DataSource dataSource;

    public Database(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource);
    }

    public static Database fromEnvironment() {
        PGSimpleDataSource source = new PGSimpleDataSource();
        source.setServerNames(new String[]{setting("FRIENDS_DB_HOST", "127.0.0.1")});
        source.setPortNumbers(new int[]{Integer.parseInt(setting("FRIENDS_DB_PORT", "5432"))});
        source.setDatabaseName(setting("FRIENDS_DB_NAME", "friends"));
        source.setUser(setting("FRIENDS_DB_USER", "friends"));
        source.setPassword(setting("FRIENDS_DB_PASSWORD", "friends"));
        return new Database(source);
    }

    public <T> T transaction(Work<T> work) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                T result = work.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException | Error failure) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            }
        }
    }

    private static String setting(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isEmpty() ? fallback : value;
    }

    @FunctionalInterface
    public interface Work<T> {
        T run(Connection connection) throws SQLException;
    }
}
