package ru.vovandiya.friends.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ReferralCodeGeneratorTest {
    @Test
    void generatesEightUppercaseAlphanumericCharacters() {
        ReferralCodeGenerator generator = new RandomReferralCodeGenerator();
        Set<String> codes = new HashSet<>();

        for (int index = 0; index < 200; index++) {
            String code = generator.generate();
            assertTrue(code.matches("[A-Z0-9]{8}"), code);
            codes.add(code);
        }

        assertEquals(200, codes.size());
    }
}
