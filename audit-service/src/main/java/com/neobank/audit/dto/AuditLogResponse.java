package com.neobank.audit.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class AuditLogResponse {
    private String transactionRef;
    private String performedBy;
    private String action;
    private String entityType;
    private String entityId;
    private String details;
    private LocalDateTime occurredAt;
    private LocalDateTime recordedAt;
}
