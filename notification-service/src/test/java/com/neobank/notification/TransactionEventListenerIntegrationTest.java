package com.neobank.notification;

import com.neobank.notification.document.NotificationLog;
import com.neobank.notification.kafka.TransactionEvent;
import com.neobank.notification.repository.NotificationLogRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * End-to-end proof that a message published to "txn-events-test" is actually
 * picked up by TransactionEventListener, processed by NotificationServiceImpl,
 * and results in NotificationLog documents being persisted — not just that the
 * individual classes work in isolation under Mockito.
 */
@SpringBootTest
@EmbeddedKafka(partitions = 1, topics = {"txn-events-test", "txn-events-test.DLT"})
@ActiveProfiles("test")
@Import(TestKafkaProducerConfig.class)
@DisplayName("TransactionEventListener Integration Test (Embedded Kafka)")
class TransactionEventListenerIntegrationTest {

    @Autowired private KafkaTemplate<String, TransactionEvent> testKafkaTemplate;
    @Autowired private NotificationLogRepository notificationLogRepository;

    @BeforeEach
    void setUp() {
        notificationLogRepository.deleteAll();
    }

    @Test
    @DisplayName("Publishing a TransactionEvent results in 2 NotificationLog entries (email + SMS) within a few seconds")
    void publishingEvent_resultsInPersistedNotificationLogs() {
        String eventId = UUID.randomUUID().toString();
        String transactionRef = UUID.randomUUID().toString();

        TransactionEvent event = TransactionEvent.builder()
                .eventId(eventId)
                .eventType("TXN_SUCCESS")
                .transactionRef(transactionRef)
                .fromAccount("40211111111111")
                .toAccount("40212222222222")
                .amount(new BigDecimal("500.00"))
                .currency("INR")
                .initiatedBy("integration-test-user")
                .occurredAt(LocalDateTime.now())
                .build();

        testKafkaTemplate.send("txn-events-test", transactionRef, event);

        // Poll instead of a fixed sleep — Kafka consumption is async and the
        // exact timing depends on poll intervals, embedded broker startup, etc.
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            var logs = notificationLogRepository.findByUserUuid(
                    "integration-test-user",
                    org.springframework.data.domain.PageRequest.of(0, 10)
            );
            assertThat(logs.getContent()).hasSize(2);
            assertThat(logs.getContent())
                    .extracting(NotificationLog::getTransactionRef)
                    .containsOnly(transactionRef);
        });
    }
}
