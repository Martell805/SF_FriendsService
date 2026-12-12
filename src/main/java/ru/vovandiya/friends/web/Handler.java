package ru.vovandiya.friends.web;

import java.io.IOException;

@FunctionalInterface
public interface Handler {
    Response handle(Request request) throws IOException;
}
