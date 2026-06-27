package com.neobank.audit;

import com.neobank.audit.kafka.TransactionEvent;
import com.neobank.audit.repository.AuditLogRepository;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Proves the actual Kafka consumption path: a TransactionEvent published to
 * "txn-events-audit-test" is picked up by TransactionEventListener (group-id
 * "audit-service-group"), processed by AuditServiceImpl, and results in a
 * persisted AuditLog document — not just that the individual classes work in
 * isolation under Mockito.
 */
@SpringBootTest
@EmbeddedKafka(partitions = 1, topics = {"txn-events-audit-test", "txn-events-audit-test.DLT"})
@ActiveProfiles("test")
@Import(TestKafkaProducerConfig.class)
@DisplayName("Audit TransactionEventListener Integration Test (Embedded Kafka)")
class TransactionEventListenerIntegrationTest {

    @Autowired private KafkaTemplate<String, TransactionEvent> testKafkaTemplate;
    @Autowired private AuditLogRepository auditLogRepository;

    @BeforeEach
    void setUp() {
        auditLogRepository.deleteAll();
    }

    @Test
    @DisplayName("Publishing a TransactionEvent results in exactly one persisted AuditLog")
    void publishingEvent_resultsInPersistedAuditLog() {
        String eventId = UUID.randomUUID().toString();
        String transactionRef = UUID.randomUUID().toString();

        TransactionEvent event = TransactionEvent.builder()
                .eventId(eventId)
                .eventType("TXN_SUCCESS")
                .transactionRef(transactionRef)
                .fromAccount("40211111111111")
                .toAccount("40212222222222")
                .amount(new BigDecimal("1000.00"))
                .currency("INR")
                .initiatedBy("audit-integration-test-user")
                .occurredAt(LocalDateTime.now())
                .build();

        testKafkaTemplate.send("txn-events-audit-test", transactionRef, event);

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            var logs = auditLogRepository.findByPerformedBy(
                    "audit-integration-test-user",
                    org.springframework.data.domain.PageRequest.of(0, 10)
            );
            assertThat(logs.getContent()).hasSize(1);
            assertThat(logs.getContent().get(0).getTransactionRef()).isEqualTo(transactionRef);
            assertThat(logs.getContent().get(0).getAction()).isEqualTo("TXN_SUCCESS");
        });
    }

    @Test
    @DisplayName("Redelivering the SAME event (same eventId) does not create a duplicate AuditLog")
    void redeliveredEvent_doesNotCreateDuplicate() {
        String eventId = UUID.randomUUID().toString();
        String transactionRef = UUID.randomUUID().toString();

        TransactionEvent event = TransactionEvent.builder()
                .eventId(eventId)
                .eventType("TXN_SUCCESS")
                .transactionRef(transactionRef)
                .fromAccount("40213333333333")
                .toAccount("40214444444444")
                .amount(new BigDecimal("200.00"))
                .currency("INR")
                .initiatedBy("audit-dedup-test-user")
                .occurredAt(LocalDateTime.now())
                .build();

        // Publish the exact same event twice — simulates a Kafka redelivery
        // (e.g. consumer crashed after processing but before committing offset).
        testKafkaTemplate.send("txn-events-audit-test", transactionRef, event);
        testKafkaTemplate.send("txn-events-audit-test", transactionRef, event);

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            var logs = auditLogRepository.findByPerformedBy(
                    "audit-dedup-test-user",
                    org.springframework.data.domain.PageRequest.of(0, 10)
            );
            assertThat(logs.getContent())
                    .as("Exactly one AuditLog should exist despite the event being delivered twice")
                    .hasSize(1);
        });
    }
}
