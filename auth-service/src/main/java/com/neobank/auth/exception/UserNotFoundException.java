package com.neobank.auth.exception;

public class UserNotFoundException extends AuthException {
    public UserNotFoundException(String identifier) {
        super("User not found: " + identifier);
    }
}
