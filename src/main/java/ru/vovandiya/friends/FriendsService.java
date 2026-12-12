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
        WebServer server = createServer(new InetSocketAddress(port));
        server.start();
        Runtime.getRuntime().addShutdownHook(new Thread(server::close));
    }

    static WebServer createServer(InetSocketAddress address) {
        WebServer server = new WebServer(address);
        server.route("GET", "/health", request -> Response.text(200, "OK"));
        server.route("GET", "/hello", request -> Response.text(200, "Hello, Friends Service!"));
        return server;
    }
}
