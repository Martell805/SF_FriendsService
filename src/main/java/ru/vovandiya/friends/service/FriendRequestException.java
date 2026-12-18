package ru.vovandiya.friends.service;

public final class FriendRequestException extends RuntimeException {
    private final Reason reason;

    public FriendRequestException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }

    public enum Reason {
        SELF_REQUEST,
        RECIPIENT_NOT_FOUND,
        ALREADY_FRIENDS,
        INCOMING_REQUEST_EXISTS,
        REQUEST_NOT_FOUND,
        NOT_RECIPIENT,
        DECISION_CONFLICT
    }
}
