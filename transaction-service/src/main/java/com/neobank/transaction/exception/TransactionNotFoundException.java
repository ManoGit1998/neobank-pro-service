package com.neobank.transaction.exception;

public class TransactionNotFoundException extends TransactionException {
    public TransactionNotFoundException(String ref) {
        super("Transaction not found: " + ref);
    }
}
