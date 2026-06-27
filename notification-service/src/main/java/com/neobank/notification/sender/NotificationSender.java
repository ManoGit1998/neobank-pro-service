package com.neobank.notification.sender;

import com.neobank.notification.document.NotificationChannel;

/**
 * Abstraction over the actual delivery mechanism. In this project, both
 * implementations are mocked (logged, not actually sent) — swapping in a
 * real provider (AWS SES for email, Twilio/AWS SNS for SMS) means implementing
 * this interface again without touching the Kafka listener or service layer
 * at all. That separation of concerns is the point being demonstrated here.
 */
public interface NotificationSender {

    NotificationChannel getChannel();

    /**
     * @return true if delivery succeeded, false otherwise. Does not throw for
     * expected delivery failures (e.g. invalid recipient) — only for genuinely
     * unexpected errors, which the Kafka listener's error handler then routes
     * to the dead letter topic.
     */
    boolean send(String recipient, String subject, String message);
}
