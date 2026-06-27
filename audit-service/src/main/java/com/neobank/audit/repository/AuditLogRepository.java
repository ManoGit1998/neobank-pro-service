package com.neobank.audit.repository;

import com.neobank.audit.document.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

/**
 * Extends MongoRepository (which technically does expose delete/update methods
 * at the Spring Data level) — true immutability enforcement happens at the
 * service/controller layer, where AuditService intentionally exposes ONLY
 * save() and read methods, never delete or update, to the rest of the
 * application. See AuditServiceImpl and AuditController.
 */
@Repository
public interface AuditLogRepository extends MongoRepository<AuditLog, String> {

    Page<AuditLog> findByPerformedBy(String performedBy, Pageable pageable);

    Page<AuditLog> findByTransactionRef(String transactionRef, Pageable pageable);

    boolean existsByEventId(String eventId);
}
