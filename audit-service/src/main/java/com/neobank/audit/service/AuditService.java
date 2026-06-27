package com.neobank.audit.service;

import com.neobank.audit.document.AuditLog;
import com.neobank.audit.kafka.TransactionEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface AuditService {

    void recordTransactionEvent(TransactionEvent event);

    Page<AuditLog> getLogsForUser(String userUuid, Pageable pageable);

    Page<AuditLog> getLogsForTransaction(String transactionRef, Pageable pageable);

    // Intentionally no update(...) or delete(...) methods on this interface —
    // see AuditLog's class-level javadoc for why.
}
