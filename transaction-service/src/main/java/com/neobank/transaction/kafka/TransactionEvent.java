package com.neobank.transaction.kafka;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Published to the "txn-events" topic after a transfer reaches a terminal
 * state (SUCCESS or FAILED). Consumed independently by Notification Service
 * (sends SMS/email) and Audit Service (writes an immutable log) — Transaction
 * Service doesn't know or care who's listening, which is the whole point of
 * using Kafka here instead of calling those services directly via REST.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransactionEvent {

    private String eventId;          // unique per event, NOT the same as transactionRef
    private String eventType;        // TXN_SUCCESS, TXN_FAILED
    private String transactionRef;   // the idempotency key — correlates back to the transaction
    private String fromAccount;
    private String toAccount;
    private BigDecimal amount;
    private String currency;
    private String initiatedBy;      // user UUID
    private LocalDateTime occurredAt;
}
