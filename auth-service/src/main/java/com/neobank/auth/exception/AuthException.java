package com.neobank.auth.exception;

// ── Base exception ──────────────────────────────────────────────────────────
public class AuthException extends RuntimeException {
    public AuthException(String message) {
        super(message);
    }
}
