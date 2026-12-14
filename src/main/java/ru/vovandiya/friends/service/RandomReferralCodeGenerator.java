package ru.vovandiya.friends.service;

import java.security.SecureRandom;

public final class RandomReferralCodeGenerator implements ReferralCodeGenerator {
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final int CODE_LENGTH = 8;

    private final SecureRandom random = new SecureRandom();

    @Override
    public String generate() {
        char[] code = new char[CODE_LENGTH];
        for (int index = 0; index < CODE_LENGTH; index++) {
            code[index] = ALPHABET.charAt(random.nextInt(ALPHABET.length()));
        }
        return new String(code);
    }
}
