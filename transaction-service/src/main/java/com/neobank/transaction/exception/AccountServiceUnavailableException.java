package com.neobank.transaction.exception;

/**
 * Thrown by the Resilience4j fallback method when Account Service is down,
 * timing out, or the circuit breaker is OPEN. Mapped to 503 by the global
 * exception handler — distinct from a 4xx business error, since this means
 * "try again shortly", not "this request is invalid".
 */
public class AccountServiceUnavailableException extends TransactionException {
    public AccountServiceUnavailableException(String accountNumber) {
        super("Account service is temporarily unavailable for account: " + accountNumber);
    }
}
