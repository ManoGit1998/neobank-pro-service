package com.neobank.audit.controller;

import com.neobank.audit.document.AuditLog;
import com.neobank.audit.dto.ApiResponse;
import com.neobank.audit.dto.AuditLogResponse;
import com.neobank.audit.dto.PagedResponse;
import com.neobank.audit.service.AuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/audit")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','MANAGER')")   // class-level: every endpoint here is compliance-sensitive
@Tag(name = "Audit", description = "Read-only, immutable audit trail (Admin/Manager only). No write API — this is a pure Kafka consumer.")
public class AuditController {

    private final AuditService auditService;

    // ── GET /api/v1/audit/user/{userUuid} ────────────────────────────────────
    @GetMapping("/user/{userUuid}")
    @Operation(summary = "Get all audit log entries for a specific user, paginated")
    public ResponseEntity<ApiResponse<PagedResponse<AuditLogResponse>>> getLogsForUser(
            @PathVariable String userUuid,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        Pageable pageable = PageRequest.of(page, size, Sort.by("recordedAt").descending());
        Page<AuditLog> logs = auditService.getLogsForUser(userUuid, pageable);

        return ResponseEntity.ok(ApiResponse.success(
                "Audit logs retrieved successfully", PagedResponse.from(logs.map(this::toResponse))
        ));
    }

    // ── GET /api/v1/audit/transaction/{ref} ──────────────────────────────────
    @GetMapping("/transaction/{ref}")
    @Operation(summary = "Get the full audit trail for a specific transaction reference")
    public ResponseEntity<ApiResponse<PagedResponse<AuditLogResponse>>> getLogsForTransaction(
            @PathVariable String ref,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        Pageable pageable = PageRequest.of(page, size, Sort.by("recordedAt").descending());
        Page<AuditLog> logs = auditService.getLogsForTransaction(ref, pageable);

        return ResponseEntity.ok(ApiResponse.success(
                "Audit logs retrieved successfully", PagedResponse.from(logs.map(this::toResponse))
        ));
    }

    private AuditLogResponse toResponse(AuditLog log) {
        return AuditLogResponse.builder()
                .transactionRef(log.getTransactionRef())
                .performedBy(log.getPerformedBy())
                .action(log.getAction())
                .entityType(log.getEntityType())
                .entityId(log.getEntityId())
                .details(log.getDetails())
                .occurredAt(log.getOccurredAt())
                .recordedAt(log.getRecordedAt())
                .build();
    }
}
