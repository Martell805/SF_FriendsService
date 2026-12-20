package ru.vovandiya.friends;

import java.io.IOException;
import java.net.InetSocketAddress;
import ru.vovandiya.friends.api.ApiRoutes;
import ru.vovandiya.friends.api.FriendRequestRoutes;
import ru.vovandiya.friends.api.FriendshipRoutes;
import ru.vovandiya.friends.db.Database;
import ru.vovandiya.friends.service.AccountService;
import ru.vovandiya.friends.service.FriendRequestService;
import ru.vovandiya.friends.service.FriendshipService;
import ru.vovandiya.friends.web.Response;
import ru.vovandiya.friends.web.WebServer;

public final class FriendsService {
    private FriendsService() {
    }

    public static void main(String[] args) throws IOException {
        int port = args.length == 0 ? 8080 : Integer.parseInt(args[0]);
        WebServer server = createServer(new InetSocketAddress(port), Database.fromEnvironment());
        server.start();
        Runtime.getRuntime().addShutdownHook(new Thread(server::close));
    }

    static WebServer createServer(InetSocketAddress address, Database database) {
        WebServer server = new WebServer(address);
        server.route("GET", "/health", request -> Response.text(200, "OK"));
        AccountService accounts = new AccountService(database);
        ApiRoutes.register(server, accounts);
        FriendRequestRoutes.register(server, accounts, new FriendRequestService(database));
        FriendshipRoutes.register(server, accounts, new FriendshipService(database));
        return server;
    }
}
