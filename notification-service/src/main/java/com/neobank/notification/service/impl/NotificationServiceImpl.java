package com.neobank.notification.service.impl;

import com.neobank.notification.document.NotificationChannel;
import com.neobank.notification.document.NotificationLog;
import com.neobank.notification.document.NotificationStatus;
import com.neobank.notification.kafka.TransactionEvent;
import com.neobank.notification.repository.NotificationLogRepository;
import com.neobank.notification.sender.NotificationSender;
import com.neobank.notification.service.NotificationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Slf4j
public class NotificationServiceImpl implements NotificationService {

    private final NotificationLogRepository notificationLogRepository;
    private final Map<NotificationChannel, NotificationSender> sendersByChannel;

    /**
     * Spring injects ALL NotificationSender beans as a List here — the Strategy
     * pattern via dependency injection. Adding a third channel (e.g. PUSH) later
     * means writing one new @Component implementing NotificationSender; this
     * service class needs zero changes.
     */
    public NotificationServiceImpl(NotificationLogRepository notificationLogRepository,
                                    List<NotificationSender> senders) {
        this.notificationLogRepository = notificationLogRepository;
        this.sendersByChannel = senders.stream()
                .collect(Collectors.toMap(NotificationSender::getChannel, s -> s));
    }

    @Override
    public void processTransactionEvent(TransactionEvent event) {
        // Idempotency at the consumer level too: if Kafka redelivers this exact
        // event (e.g. consumer crashed after sending but before committing the
        // offset), we don't want to spam the user with duplicate SMS/emails.
        // existsByEventIdAndChannel acts as the consumer-side dedup check,
        // complementing (not replacing) Transaction Service's producer-side
        // idempotency on transactionRef.
        dispatch(event, NotificationChannel.EMAIL);
        dispatch(event, NotificationChannel.SMS);
    }

    private void dispatch(TransactionEvent event, NotificationChannel channel) {
        if (notificationLogRepository.existsByEventIdAndChannel(event.getEventId(), channel)) {
            log.info("Notification already sent for eventId={}, channel={} — skipping duplicate", event.getEventId(), channel);
            return;
        }

        NotificationSender sender = sendersByChannel.get(channel);
        String recipient = resolveRecipient(event, channel);
        String subject = buildSubject(event);
        String message = buildMessage(event);

        boolean delivered;
        String failureReason = null;
        try {
            delivered = sender.send(recipient, subject, message);
        } catch (Exception e) {
            log.error("Unexpected error sending {} notification for eventId={}: {}", channel, event.getEventId(), e.getMessage());
            delivered = false;
            failureReason = e.getMessage();
        }

        NotificationLog notificationLog = NotificationLog.builder()
                .eventId(event.getEventId())
                .transactionRef(event.getTransactionRef())
                .userUuid(event.getInitiatedBy())
                .channel(channel)
                .recipient(recipient)
                .subject(subject)
                .message(message)
                .status(delivered ? NotificationStatus.SENT : NotificationStatus.FAILED)
                .failureReason(failureReason)
                .build();

        notificationLogRepository.save(notificationLog);
    }

    @Override
    public Page<NotificationLog> getNotificationsForUser(String userUuid, Pageable pageable) {
        return notificationLogRepository.findByUserUuid(userUuid, pageable);
    }

    // ── Private helpers ──────────────────────────────────────────────────────

    private String resolveRecipient(TransactionEvent event, NotificationChannel channel) {
        // In a real system: look up the user's actual email/phone via User
        // Service (Feign call) using event.getInitiatedBy(). Mocked here since
        // User Service isn't part of this project's scope.
        return channel == NotificationChannel.EMAIL
                ? event.getInitiatedBy() + "@neobank.com"
                : "+91-XXXXXXXXXX";
    }

    private String buildSubject(TransactionEvent event) {
        return "TXN_SUCCESS".equals(event.getEventType())
                ? "Transaction Successful"
                : "Transaction Failed";
    }

    private String buildMessage(TransactionEvent event) {
        if ("TXN_SUCCESS".equals(event.getEventType())) {
            return String.format(
                    "Your transfer of %s %s from %s to %s was successful. Ref: %s",
                    event.getCurrency(), event.getAmount(), event.getFromAccount(), event.getToAccount(), event.getTransactionRef()
            );
        }
        return String.format(
                "Your transfer of %s %s could not be completed. Ref: %s. Please check your transaction history for details.",
                event.getCurrency(), event.getAmount(), event.getTransactionRef()
        );
    }
}
