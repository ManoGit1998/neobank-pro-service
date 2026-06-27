package com.neobank.audit.service.impl;

import com.neobank.audit.document.AuditLog;
import com.neobank.audit.kafka.TransactionEvent;
import com.neobank.audit.repository.AuditLogRepository;
import com.neobank.audit.service.AuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuditServiceImpl implements AuditService {

    private final AuditLogRepository auditLogRepository;

    @Override
    public void recordTransactionEvent(TransactionEvent event) {
        // Consumer-side dedup, same idea as Notification Service's
        // existsByEventIdAndChannel — but simpler here since Audit Service
        // only ever writes ONE record per event (no per-channel fan-out).
        // Protects against duplicate audit entries if Kafka redelivers a
        // message this consumer already successfully processed.
        if (auditLogRepository.existsByEventId(event.getEventId())) {
            log.info("Audit log already recorded for eventId={} — skipping duplicate", event.getEventId());
            return;
        }

        AuditLog auditLog = AuditLog.builder()
                .eventId(event.getEventId())
                .transactionRef(event.getTransactionRef())
                .performedBy(event.getInitiatedBy())
                .action(event.getEventType())
                .entityType("TRANSACTION")
                .entityId(event.getTransactionRef())
                .details(buildDetails(event))
                .occurredAt(event.getOccurredAt())
                .recordedAt(LocalDateTime.now())
                .build();

        auditLogRepository.save(auditLog);
        log.info("Audit log recorded: eventId={}, action={}, ref={}",
                event.getEventId(), event.getEventType(), event.getTransactionRef());
    }

    @Override
    public Page<AuditLog> getLogsForUser(String userUuid, Pageable pageable) {
        return auditLogRepository.findByPerformedBy(userUuid, pageable);
    }

    @Override
    public Page<AuditLog> getLogsForTransaction(String transactionRef, Pageable pageable) {
        return auditLogRepository.findByTransactionRef(transactionRef, pageable);
    }

    private String buildDetails(TransactionEvent event) {
        return String.format(
                "%s: %s %s transferred from %s to %s (ref: %s)",
                event.getEventType(),
                event.getCurrency(),
                event.getAmount(),
                event.getFromAccount() != null ? event.getFromAccount() : "N/A",
                event.getToAccount() != null ? event.getToAccount() : "N/A",
                event.getTransactionRef()
        );
    }
}
