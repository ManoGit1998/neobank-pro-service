package com.neobank.notification.sender;

import com.neobank.notification.document.NotificationChannel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Mock SMS sender — logs instead of actually calling Twilio / AWS SNS.
 * See EmailNotificationSender for the rationale on why this is mocked
 * rather than wired to a real provider in this project.
 */
@Component
@Slf4j
public class SmsNotificationSender implements NotificationSender {

    @Override
    public NotificationChannel getChannel() {
        return NotificationChannel.SMS;
    }

    @Override
    public boolean send(String recipient, String subject, String message) {
        // In production: call Twilio / AWS SNS API here.
        log.info("[MOCK SMS] To: {} | Message: {}", recipient, message);
        return true;
    }
}
