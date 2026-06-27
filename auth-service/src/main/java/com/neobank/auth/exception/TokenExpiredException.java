package com.neobank.auth.exception;

public class TokenExpiredException extends AuthException {
    public TokenExpiredException() {
        super("Token has expired");
    }
}
