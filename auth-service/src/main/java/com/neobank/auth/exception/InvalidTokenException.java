package com.neobank.auth.exception;

public class InvalidTokenException extends AuthException {
    public InvalidTokenException(String reason) {
        super("Invalid token: " + reason);
    }
}
