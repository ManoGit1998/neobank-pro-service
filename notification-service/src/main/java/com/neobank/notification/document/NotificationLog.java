package com.neobank.notification.document;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/**
 * MongoDB is a natural fit here, not MySQL: notification "shape" varies by
 * channel and event type (an SMS log has different relevant fields than an
 * email log; a loan-approval notification differs from a transfer alert),
 * and this collection is purely write-heavy/append-only history — no joins,
 * no relational integrity needed, exactly the kind of schema-flexible,
 * high-volume data MongoDB suits better than a rigid MySQL table.
 */
@Document(collection = "notifications")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificationLog {

    @Id
    private String id;

    @Indexed
    private String eventId;           // correlates back to the Kafka TransactionEvent.eventId

    @Indexed
    private String transactionRef;    // correlates back to the original transaction

    @Indexed
    private String userUuid;          // recipient

    private NotificationChannel channel;
    private String recipient;          // email address or phone number (mocked here)
    private String subject;
    private String message;

    private NotificationStatus status;
    private String failureReason;

    @CreatedDate
    private LocalDateTime sentAt;
}
