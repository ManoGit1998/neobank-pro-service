package com.neobank.notification.kafka;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Mirrors com.neobank.transaction.kafka.TransactionEvent field-for-field.
 * Deliberately NOT shared via a common library between producer and consumer
 * services — each service owns its own view of the contract. The tradeoff is
 * that a field rename in Transaction Service silently breaks deserialization
 * here unless caught by a contract test; in a larger system this is exactly
 * the kind of thing a schema registry (e.g. Confluent Schema Registry with
 * Avro) is built to catch at publish-time instead of at runtime.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransactionEvent {

    private String eventId;
    private String eventType;        // TXN_SUCCESS, TXN_FAILED
    private String transactionRef;
    private String fromAccount;
    private String toAccount;
    private BigDecimal amount;
    private String currency;
    private String initiatedBy;
    private LocalDateTime occurredAt;
}
