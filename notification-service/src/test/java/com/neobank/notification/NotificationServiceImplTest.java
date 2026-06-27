package com.neobank.notification;

import com.neobank.notification.document.NotificationChannel;
import com.neobank.notification.document.NotificationLog;
import com.neobank.notification.document.NotificationStatus;
import com.neobank.notification.kafka.TransactionEvent;
import com.neobank.notification.repository.NotificationLogRepository;
import com.neobank.notification.sender.NotificationSender;
import com.neobank.notification.service.impl.NotificationServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("NotificationService Unit Tests")
class NotificationServiceImplTest {

    @Mock private NotificationLogRepository notificationLogRepository;
    @Mock private NotificationSender emailSender;
    @Mock private NotificationSender smsSender;

    private NotificationServiceImpl notificationService;

    private TransactionEvent successEvent;

    @BeforeEach
    void setUp() {
        when(emailSender.getChannel()).thenReturn(NotificationChannel.EMAIL);
        when(smsSender.getChannel()).thenReturn(NotificationChannel.SMS);

        notificationService = new NotificationServiceImpl(
                notificationLogRepository,
                List.of(emailSender, smsSender)
        );

        successEvent = TransactionEvent.builder()
                .eventId("event-uuid-1")
                .eventType("TXN_SUCCESS")
                .transactionRef("txn-ref-1")
                .fromAccount("40211111111111")
                .toAccount("40212222222222")
                .amount(new BigDecimal("250.00"))
                .currency("INR")
                .initiatedBy("customer-uuid-1")
                .occurredAt(LocalDateTime.now())
                .build();
    }

    // ── Dual-Channel Dispatch ────────────────────────────────────────────────

    @Test
    @DisplayName("processTransactionEvent: dispatches to BOTH email and SMS senders")
    void processEvent_dispatchesToBothChannels() {
        when(notificationLogRepository.existsByEventIdAndChannel(anyString(), any())).thenReturn(false);
        when(emailSender.send(anyString(), anyString(), anyString())).thenReturn(true);
        when(smsSender.send(anyString(), anyString(), anyString())).thenReturn(true);

        notificationService.processTransactionEvent(successEvent);

        verify(emailSender).send(anyString(), anyString(), anyString());
        verify(smsSender).send(anyString(), anyString(), anyString());
        verify(notificationLogRepository, times(2)).save(any(NotificationLog.class));
    }

    @Test
    @DisplayName("processTransactionEvent: successful send logs SENT status to MongoDB")
    void processEvent_successfulSend_logsSentStatus() {
        when(notificationLogRepository.existsByEventIdAndChannel(anyString(), any())).thenReturn(false);
        when(emailSender.send(anyString(), anyString(), anyString())).thenReturn(true);
        when(smsSender.send(anyString(), anyString(), anyString())).thenReturn(true);

        notificationService.processTransactionEvent(successEvent);

        ArgumentCaptor<NotificationLog> captor = ArgumentCaptor.forClass(NotificationLog.class);
        verify(notificationLogRepository, times(2)).save(captor.capture());

        assertThat(captor.getAllValues())
                .allMatch(log -> log.getStatus() == NotificationStatus.SENT)
                .extracting(NotificationLog::getTransactionRef)
                .containsOnly("txn-ref-1");
    }

    @Test
    @DisplayName("processTransactionEvent: sender returning false logs FAILED status")
    void processEvent_senderReturnsFalse_logsFailedStatus() {
        when(notificationLogRepository.existsByEventIdAndChannel(anyString(), any())).thenReturn(false);
        when(emailSender.send(anyString(), anyString(), anyString())).thenReturn(false);   // simulated delivery failure
        when(smsSender.send(anyString(), anyString(), anyString())).thenReturn(true);

        notificationService.processTransactionEvent(successEvent);

        ArgumentCaptor<NotificationLog> captor = ArgumentCaptor.forClass(NotificationLog.class);
        verify(notificationLogRepository, times(2)).save(captor.capture());

        long failedCount = captor.getAllValues().stream()
                .filter(log -> log.getStatus() == NotificationStatus.FAILED)
                .count();
        assertThat(failedCount).isEqualTo(1);
    }

    @Test
    @DisplayName("processTransactionEvent: sender throwing an exception is caught and logged as FAILED, not propagated")
    void processEvent_senderThrows_caughtAndLoggedAsFailed() {
        when(notificationLogRepository.existsByEventIdAndChannel(anyString(), any())).thenReturn(false);
        when(emailSender.send(anyString(), anyString(), anyString()))
                .thenThrow(new RuntimeException("SES connection timeout"));
        when(smsSender.send(anyString(), anyString(), anyString())).thenReturn(true);

        // Should NOT throw — a failure in one channel must not prevent the other
        // channel from being attempted, and must not propagate up to the Kafka
        // listener (which would trigger an unwanted retry/DLT cycle for what is
        // really just "email provider had a blip").
        notificationService.processTransactionEvent(successEvent);

        ArgumentCaptor<NotificationLog> captor = ArgumentCaptor.forClass(NotificationLog.class);
        verify(notificationLogRepository, times(2)).save(captor.capture());

        NotificationLog emailLog = captor.getAllValues().stream()
                .filter(log -> log.getChannel() == NotificationChannel.EMAIL)
                .findFirst().orElseThrow();
        assertThat(emailLog.getStatus()).isEqualTo(NotificationStatus.FAILED);
        assertThat(emailLog.getFailureReason()).contains("SES connection timeout");
    }

    // ── Consumer-Side Idempotency (Dedup) ───────────────────────────────────

    @Test
    @DisplayName("processTransactionEvent: already-sent eventId+channel combination is skipped, sender never called")
    void processEvent_alreadySent_skipsDuplicateDispatch() {
        when(notificationLogRepository.existsByEventIdAndChannel("event-uuid-1", NotificationChannel.EMAIL))
                .thenReturn(true);   // email already sent for this event
        when(notificationLogRepository.existsByEventIdAndChannel("event-uuid-1", NotificationChannel.SMS))
                .thenReturn(false);  // SMS not yet sent
        when(smsSender.send(anyString(), anyString(), anyString())).thenReturn(true);

        notificationService.processTransactionEvent(successEvent);

        verify(emailSender, never()).send(any(), any(), any());
        verify(smsSender).send(any(), any(), any());
        verify(notificationLogRepository, times(1)).save(any(NotificationLog.class));
    }

    @Test
    @DisplayName("processTransactionEvent: both channels already sent results in zero sender calls (full redelivery dedup)")
    void processEvent_fullRedelivery_noChannelsDispatched() {
        when(notificationLogRepository.existsByEventIdAndChannel(eq("event-uuid-1"), any())).thenReturn(true);

        notificationService.processTransactionEvent(successEvent);

        verifyNoInteractions(emailSender);
        verifyNoInteractions(smsSender);
        verify(notificationLogRepository, never()).save(any());
    }
}
