package com.neobank.account.exception;

public class AccountNotFoundException extends AccountException {
    public AccountNotFoundException(String identifier) {
        super("Account not found: " + identifier);
    }
}
