package com.neobank.audit.kafka;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Mirrors com.neobank.transaction.kafka.TransactionEvent field-for-field —
 * the third independent copy of this schema in the project (Transaction
 * Service's original, Notification Service's mirror, and this one). See
 * Notification Service's TransactionEvent for the note on why this isn't a
 * shared library, and what a schema registry would solve in a larger system.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransactionEvent {

    private String eventId;
    private String eventType;
    private String transactionRef;
    private String fromAccount;
    private String toAccount;
    private BigDecimal amount;
    private String currency;
    private String initiatedBy;
    private LocalDateTime occurredAt;
}
