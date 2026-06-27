package com.neobank.transaction.kafka;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Deliberately fire-and-forget from the caller's perspective: TransactionServiceImpl
 * does NOT block waiting for Kafka to confirm delivery before returning a response
 * to the user. The transfer itself (debit + credit + DB commit) is already done by
 * the time this publishes — a slow or even temporarily down Kafka broker should
 * never delay or fail a successful fund transfer. We still log success/failure of
 * the publish itself via the async callback, for observability.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TransactionEventProducer {

    private final KafkaTemplate<String, TransactionEvent> kafkaTemplate;

    @Value("${app.kafka.topics.txn-events}")
    private String txnEventsTopic;

    public void publishTransactionEvent(TransactionEvent event) {
        if (event.getEventId() == null) {
            event.setEventId(UUID.randomUUID().toString());
        }

        // Partition key = transactionRef, so all events for the same transaction
        // (if we ever publish more than one) land on the same partition and
        // are processed in order by any given consumer.
        kafkaTemplate.send(txnEventsTopic, event.getTransactionRef(), event)
                .whenComplete((result, ex) -> {
                    if (ex != null) {
                        log.error("Failed to publish TransactionEvent for ref={}: {}",
                                event.getTransactionRef(), ex.getMessage());
                    } else {
                        log.info("Published TransactionEvent: ref={}, type={}, partition={}, offset={}",
                                event.getTransactionRef(),
                                event.getEventType(),
                                result.getRecordMetadata().partition(),
                                result.getRecordMetadata().offset());
                    }
                });
    }
}
