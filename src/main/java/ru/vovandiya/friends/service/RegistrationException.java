package ru.vovandiya.friends.service;

public final class RegistrationException extends RuntimeException {
    private final Reason reason;

    public RegistrationException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }

    public enum Reason {
        INVALID_LOGIN,
        INVALID_REFERRAL_CODE,
        UNKNOWN_REFERRAL_CODE,
        LOGIN_TAKEN
    }
}
