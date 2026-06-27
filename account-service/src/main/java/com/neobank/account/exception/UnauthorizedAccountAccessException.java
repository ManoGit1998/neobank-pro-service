package com.neobank.account.exception;

public class UnauthorizedAccountAccessException extends AccountException {
    public UnauthorizedAccountAccessException() {
        super("You do not have permission to access this account");
    }
}
