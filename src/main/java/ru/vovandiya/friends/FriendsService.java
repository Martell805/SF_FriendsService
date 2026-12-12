package ru.vovandiya.friends;

import java.io.IOException;
import java.net.InetSocketAddress;
import ru.vovandiya.friends.web.Response;
import ru.vovandiya.friends.web.WebServer;

public final class FriendsService {
    private FriendsService() {
    }

    public static void main(String[] args) throws IOException {
        int port = args.length == 0 ? 8080 : Integer.parseInt(args[0]);
        WebServer server = new WebServer(new InetSocketAddress(port));
        server.route("GET", "/health", request -> Response.text(200, "OK"));
        server.start();
        Runtime.getRuntime().addShutdownHook(new Thread(server::close));
    }
}
