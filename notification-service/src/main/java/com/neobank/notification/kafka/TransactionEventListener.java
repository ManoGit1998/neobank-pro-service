package com.neobank.notification.kafka;

import com.neobank.notification.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

/**
 * Consumes from "txn-events", published by Transaction Service after every
 * completed (SUCCESS or FAILED) transfer. Manual acknowledgment mode
 * (configured in application.yml: enable-auto-commit=false, ack-mode=record)
 * means the offset only commits AFTER processTransactionEvent() returns
 * successfully — if the listener throws, the offset is NOT committed and
 * Kafka will redeliver the message (subject to the error handler's retry/DLT
 * policy configured in KafkaConsumerConfig).
 *
 * This listener does NOT catch exceptions itself — letting them propagate is
 * what allows DefaultErrorHandler (registered in KafkaConsumerConfig) to apply
 * its retry-then-DLT policy. Catching here would silently swallow failures
 * and defeat that entire mechanism.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TransactionEventListener {

    private final NotificationService notificationService;

    @KafkaListener(
            topics = "${app.kafka.topics.txn-events}",
            groupId = "${spring.kafka.consumer.group-id}"
    )
    public void onTransactionEvent(TransactionEvent event, Acknowledgment acknowledgment) {
        log.info("Received TransactionEvent: eventId={}, type={}, ref={}",
                event.getEventId(), event.getEventType(), event.getTransactionRef());

        notificationService.processTransactionEvent(event);

        // Only reached if processTransactionEvent() did NOT throw.
        acknowledgment.acknowledge();

        log.info("Successfully processed and acknowledged eventId={}", event.getEventId());
    }
}
