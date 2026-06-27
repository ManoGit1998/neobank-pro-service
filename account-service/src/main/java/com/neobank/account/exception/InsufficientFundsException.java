package com.neobank.account.exception;

public class InsufficientFundsException extends AccountException {
    public InsufficientFundsException(String accountNumber) {
        super("Insufficient funds in account: " + accountNumber);
    }
}
