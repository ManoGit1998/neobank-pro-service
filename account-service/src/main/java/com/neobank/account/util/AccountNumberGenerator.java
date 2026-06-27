package com.neobank.account.util;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;

/**
 * Generates a 14-digit account number: a fixed bank prefix (mimicking a real
 * IFSC-style bank code) + 10 random digits. Uniqueness is enforced by the
 * caller retrying on a rare collision (checked against the DB before save),
 * not by this generator alone.
 */
@Component
public class AccountNumberGenerator {

    private static final String BANK_PREFIX = "4021";   // arbitrary fixed NeoBank prefix
    private static final SecureRandom RANDOM = new SecureRandom();

    public String generate() {
        StringBuilder sb = new StringBuilder(BANK_PREFIX);
        for (int i = 0; i < 10; i++) {
            sb.append(RANDOM.nextInt(10));
        }
        return sb.toString();
    }
}
