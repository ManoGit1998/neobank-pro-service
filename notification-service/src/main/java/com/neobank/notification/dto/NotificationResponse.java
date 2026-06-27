package com.neobank.notification.dto;

import com.neobank.notification.document.NotificationChannel;
import com.neobank.notification.document.NotificationStatus;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class NotificationResponse {
    private String transactionRef;
    private NotificationChannel channel;
    private String recipient;
    private String subject;
    private String message;
    private NotificationStatus status;
    private LocalDateTime sentAt;
}
