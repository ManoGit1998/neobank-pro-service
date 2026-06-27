package com.neobank.audit.document;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/**
 * Deliberately @Getter only — NO @Setter, NO update methods. An audit log
 * exists to answer "what happened" with certainty; if it were mutable, it
 * would stop being trustworthy as evidence. Once written, a document in this
 * collection is never modified, only ever read. In production this would
 * also be backed by a MongoDB capped collection or a write-once storage
 * tier (e.g. S3 Object Lock) for genuine tamper-evidence — this project
 * enforces immutability at the application/code level only.
 */
@Document(collection = "audit_logs")
@Getter
@Builder
@AllArgsConstructor
public class AuditLog {

    @Id
    private String id;

    @Indexed
    private String eventId;          // correlates back to the Kafka TransactionEvent.eventId

    @Indexed
    private String transactionRef;

    @Indexed
    private String performedBy;      // user UUID who initiated the action

    private String action;            // e.g. "TRANSFER", "TRANSFER_FAILED"
    private String entityType;        // e.g. "TRANSACTION"
    private String entityId;          // the transactionRef again, as the entity identifier

    private String details;           // human-readable summary of what happened

    @CreatedDate
    private LocalDateTime occurredAt;

    @Indexed
    private LocalDateTime recordedAt; // when THIS service wrote the record — distinct from occurredAt
}
