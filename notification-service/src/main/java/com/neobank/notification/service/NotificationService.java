package com.neobank.notification.service;

import com.neobank.notification.document.NotificationLog;
import com.neobank.notification.kafka.TransactionEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface NotificationService {

    /**
     * Dispatches both an email and an SMS notification for a transaction event,
     * logging the outcome of each to MongoDB regardless of success/failure.
     */
    void processTransactionEvent(TransactionEvent event);

    Page<NotificationLog> getNotificationsForUser(String userUuid, Pageable pageable);
}
