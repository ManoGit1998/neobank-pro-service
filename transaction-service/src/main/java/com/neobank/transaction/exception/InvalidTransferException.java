package com.neobank.transaction.exception;

public class InvalidTransferException extends TransactionException {
    public InvalidTransferException(String message) {
        super(message);
    }
}
