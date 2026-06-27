package com.neobank.account.exception;

/**
 * Wraps Hibernate's OptimisticLockException / ObjectOptimisticLockingFailureException
 * into a domain-meaningful exception the GlobalExceptionHandler can map to a clean
 * 409 response, instead of leaking a raw Hibernate exception type to the client.
 */
public class ConcurrentUpdateException extends AccountException {
    public ConcurrentUpdateException(String accountNumber) {
        super("Account " + accountNumber + " was updated concurrently by another request. Please retry.");
    }
}
