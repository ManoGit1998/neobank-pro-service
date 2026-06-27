package com.neobank.audit;

import com.neobank.audit.document.AuditLog;
import com.neobank.audit.kafka.TransactionEvent;
import com.neobank.audit.repository.AuditLogRepository;
import com.neobank.audit.service.impl.AuditServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("AuditService Unit Tests")
class AuditServiceImplTest {

    @Mock private AuditLogRepository auditLogRepository;

    @InjectMocks private AuditServiceImpl auditService;

    private TransactionEvent successEvent;

    @BeforeEach
    void setUp() {
        successEvent = TransactionEvent.builder()
                .eventId("audit-event-uuid-1")
                .eventType("TXN_SUCCESS")
                .transactionRef("audit-txn-ref-1")
                .fromAccount("40211111111111")
                .toAccount("40212222222222")
                .amount(new BigDecimal("750.00"))
                .currency("INR")
                .initiatedBy("customer-uuid-9")
                .occurredAt(LocalDateTime.now())
                .build();
    }

    // ── Recording ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("recordTransactionEvent: saves exactly one AuditLog with correct field mapping")
    void recordEvent_savesCorrectlyMappedLog() {
        when(auditLogRepository.existsByEventId("audit-event-uuid-1")).thenReturn(false);

        auditService.recordTransactionEvent(successEvent);

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository, times(1)).save(captor.capture());

        AuditLog saved = captor.getValue();
        assertThat(saved.getEventId()).isEqualTo("audit-event-uuid-1");
        assertThat(saved.getTransactionRef()).isEqualTo("audit-txn-ref-1");
        assertThat(saved.getPerformedBy()).isEqualTo("customer-uuid-9");
        assertThat(saved.getAction()).isEqualTo("TXN_SUCCESS");
        assertThat(saved.getEntityType()).isEqualTo("TRANSACTION");
        assertThat(saved.getEntityId()).isEqualTo("audit-txn-ref-1");
        assertThat(saved.getDetails()).contains("750.00").contains("40211111111111").contains("40212222222222");
        assertThat(saved.getRecordedAt()).isNotNull();
    }

    @Test
    @DisplayName("recordTransactionEvent: FAILED events are recorded too, not just SUCCESS")
    void recordEvent_failedEvent_isAlsoRecorded() {
        TransactionEvent failedEvent = TransactionEvent.builder()
                .eventId("audit-event-uuid-2")
                .eventType("TXN_FAILED")
                .transactionRef("audit-txn-ref-2")
                .amount(new BigDecimal("100.00"))
                .currency("INR")
                .initiatedBy("customer-uuid-10")
                .occurredAt(LocalDateTime.now())
                .build();

        when(auditLogRepository.existsByEventId("audit-event-uuid-2")).thenReturn(false);

        auditService.recordTransactionEvent(failedEvent);

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(captor.capture());
        assertThat(captor.getValue().getAction()).isEqualTo("TXN_FAILED");
    }

    // ── Consumer-Side Dedup ──────────────────────────────────────────────────

    @Test
    @DisplayName("recordTransactionEvent: duplicate eventId is skipped, save() never called")
    void recordEvent_duplicateEventId_skipsSave() {
        when(auditLogRepository.existsByEventId("audit-event-uuid-1")).thenReturn(true);

        auditService.recordTransactionEvent(successEvent);

        verify(auditLogRepository, never()).save(any());
    }

    // ── Immutability (structural assertion on the document class itself) ────

    @Test
    @DisplayName("AuditLog class has no public setters — enforces immutability at compile time")
    void auditLog_hasNoPublicSetters() {
        boolean hasSetter = java.util.Arrays.stream(AuditLog.class.getDeclaredMethods())
                .anyMatch(method ->
                        method.getName().startsWith("set")
                        && Modifier.isPublic(method.getModifiers())
                );

        assertThat(hasSetter)
                .as("AuditLog must not expose any public setter methods — audit records are append-only")
                .isFalse();
    }

    @Test
    @DisplayName("AuditService interface exposes no update or delete methods")
    void auditServiceInterface_hasNoUpdateOrDeleteMethods() {
        boolean hasMutationMethod = java.util.Arrays.stream(
                com.neobank.audit.service.AuditService.class.getDeclaredMethods())
                .anyMatch(method ->
                        method.getName().toLowerCase().contains("update")
                        || method.getName().toLowerCase().contains("delete")
                );

        assertThat(hasMutationMethod)
                .as("AuditService must only expose record/read operations, never update or delete")
                .isFalse();
    }
}
