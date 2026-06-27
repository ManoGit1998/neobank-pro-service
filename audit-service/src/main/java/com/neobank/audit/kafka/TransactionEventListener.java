package com.neobank.audit.kafka;

import com.neobank.audit.service.AuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

/**
 * Subscribes to the SAME "txn-events" topic Notification Service consumes —
 * but with group-id "audit-service-group" (configured in application.yml),
 * a different consumer group than Notification Service's
 * "notification-service-group". Kafka's delivery model means every message
 * published to this topic is delivered ONCE to each distinct consumer group,
 * independently. Notification Service and Audit Service never compete for
 * partitions or steal messages from each other — they each get their own
 * complete copy of the stream. This is the single concept this service
 * exists to demonstrate.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TransactionEventListener {

    private final AuditService auditService;

    @KafkaListener(
            topics = "${app.kafka.topics.txn-events}",
            groupId = "${spring.kafka.consumer.group-id}"
    )
    public void onTransactionEvent(TransactionEvent event, Acknowledgment acknowledgment) {
        log.info("Audit consumer received TransactionEvent: eventId={}, type={}, ref={}",
                event.getEventId(), event.getEventType(), event.getTransactionRef());

        auditService.recordTransactionEvent(event);

        acknowledgment.acknowledge();
    }
}
