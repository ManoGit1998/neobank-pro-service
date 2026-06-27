package com.neobank.notification.controller;

import com.neobank.notification.document.NotificationLog;
import com.neobank.notification.dto.ApiResponse;
import com.neobank.notification.dto.NotificationResponse;
import com.neobank.notification.dto.PagedResponse;
import com.neobank.notification.security.CurrentUser;
import com.neobank.notification.security.CurrentUserPrincipal;
import com.neobank.notification.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
@Tag(name = "Notifications", description = "Read-only notification history (this service has no write API — it's a pure Kafka consumer)")
public class NotificationController {

    private final NotificationService notificationService;

    // ── GET /api/v1/notifications/my ─────────────────────────────────────────
    @GetMapping("/my")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Get the logged-in customer's notification history (email + SMS log)")
    public ResponseEntity<ApiResponse<PagedResponse<NotificationResponse>>> getMyNotifications(
            @CurrentUser CurrentUserPrincipal currentUser,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        Pageable pageable = PageRequest.of(page, size, Sort.by("sentAt").descending());
        Page<NotificationLog> logs = notificationService.getNotificationsForUser(currentUser.getUserUuid(), pageable);

        PagedResponse<NotificationResponse> response = PagedResponse.from(logs.map(this::toResponse));
        return ResponseEntity.ok(ApiResponse.success("Notifications retrieved successfully", response));
    }

    private NotificationResponse toResponse(NotificationLog log) {
        return NotificationResponse.builder()
                .transactionRef(log.getTransactionRef())
                .channel(log.getChannel())
                .recipient(log.getRecipient())
                .subject(log.getSubject())
                .message(log.getMessage())
                .status(log.getStatus())
                .sentAt(log.getSentAt())
                .build();
    }
}
