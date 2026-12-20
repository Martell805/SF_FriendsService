package ru.vovandiya.friends.service;

import java.sql.SQLException;
import java.util.List;
import ru.vovandiya.friends.db.Database;
import ru.vovandiya.friends.db.Friendships;
import ru.vovandiya.friends.db.UserSummary;

public final class FriendshipService {
    private final Database database;

    public FriendshipService(Database database) {
        this.database = database;
    }

    public List<UserSummary> listFriends(long userId) throws SQLException {
        return database.transaction(connection -> new Friendships(connection).listFriends(userId));
    }

    public void removeFriend(long userId, long friendId) throws SQLException {
        database.transaction(connection -> new Friendships(connection).remove(userId, friendId));
    }
}
