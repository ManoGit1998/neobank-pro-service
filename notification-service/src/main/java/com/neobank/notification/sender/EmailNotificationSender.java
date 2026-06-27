package com.neobank.notification.sender;

import com.neobank.notification.document.NotificationChannel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Mock email sender — logs instead of actually calling AWS SES / SendGrid /
 * SMTP. Swapping this for a real provider is a drop-in replacement; nothing
 * else in the service needs to change since callers only depend on the
 * NotificationSender interface.
 */
@Component
@Slf4j
public class EmailNotificationSender implements NotificationSender {

    @Override
    public NotificationChannel getChannel() {
        return NotificationChannel.EMAIL;
    }

    @Override
    public boolean send(String recipient, String subject, String message) {
        // In production: call AWS SES / SendGrid API here.
        log.info("[MOCK EMAIL] To: {} | Subject: {} | Body: {}", recipient, subject, message);
        return true;
    }
}
