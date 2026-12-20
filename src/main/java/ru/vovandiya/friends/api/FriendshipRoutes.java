package ru.vovandiya.friends.api;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import ru.vovandiya.friends.service.AccountService;
import ru.vovandiya.friends.service.FriendshipService;
import ru.vovandiya.friends.web.Response;
import ru.vovandiya.friends.web.WebServer;

public final class FriendshipRoutes {
    private static final Pattern FRIEND_ID = Pattern.compile("friendId=([0-9]+)");

    private FriendshipRoutes() {
    }

    public static void register(WebServer server, AccountService accounts, FriendshipService friendships) {
        server.route("GET", "/friends", ApiRoutes.api(request -> {
            long userId = ApiRoutes.requireCurrentUser(request, accounts).id();
            return ApiRoutes.userList("friends", friendships.listFriends(userId));
        }));
        server.route("DELETE", "/friends", ApiRoutes.api(request -> {
            long userId = ApiRoutes.requireCurrentUser(request, accounts).id();
            long friendId = readFriendId(request.uri().getRawQuery(), userId);
            friendships.removeFriend(userId, friendId);
            return Response.text(204, "");
        }));
    }

    private static long readFriendId(String query, long userId) {
        Matcher matcher = FRIEND_ID.matcher(query == null ? "" : query);
        if (!matcher.matches()) {
            throw ApiException.badRequest("invalid_id", "Expected a single numeric 'friendId' parameter");
        }
        long id;
        try {
            id = Long.parseLong(matcher.group(1));
        } catch (NumberFormatException exception) {
            throw ApiException.badRequest("invalid_id", "Parameter 'friendId' is out of range");
        }
        if (id == 0 || id == userId) {
            throw ApiException.badRequest("invalid_id", "Expected a positive ID of another user");
        }
        return id;
    }
}
