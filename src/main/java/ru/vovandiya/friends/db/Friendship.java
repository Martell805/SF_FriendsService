package ru.vovandiya.friends.db;

public record Friendship(long lowerUserId, long higherUserId) {
    public static Friendship between(long first, long second) {
        if (first == second) {
            throw new IllegalArgumentException("A friendship must involve two different users");
        }
        return new Friendship(Math.min(first, second), Math.max(first, second));
    }
}
