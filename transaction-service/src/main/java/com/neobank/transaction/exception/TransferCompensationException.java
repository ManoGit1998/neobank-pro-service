package com.neobank.transaction.exception;

/**
 * Thrown when a transfer's debit succeeds but the subsequent credit fails,
 * AND the compensating reversal (crediting the sender back) also fails.
 * This is the worst-case scenario in a distributed transfer without a true
 * saga/outbox pattern — it means manual reconciliation is needed. Logged at
 * ERROR level wherever caught; in production this would also page an on-call
 * engineer or write to a dead-letter reconciliation table.
 */
public class TransferCompensationException extends TransactionException {
    public TransferCompensationException(String transactionRef, String details) {
        super("CRITICAL: Compensation failed for transaction " + transactionRef + ": " + details);
    }
}
