//package com.neobank.transaction;
//
//import com.neobank.transaction.client.AccountOperationsService;
//import com.neobank.transaction.client.dto.AccountResponse;
//import com.neobank.transaction.dto.request.TransferRequest;
//import com.neobank.transaction.dto.response.TransactionResponse;
//import com.neobank.transaction.entity.Role;
//import com.neobank.transaction.entity.Transaction;
//import com.neobank.transaction.entity.TransactionStatus;
//import com.neobank.transaction.entity.TransactionType;
//import com.neobank.transaction.exception.AccountServiceUnavailableException;
//import com.neobank.transaction.exception.InvalidTransferException;
//import com.neobank.transaction.exception.TransferCompensationException;
//import com.neobank.transaction.kafka.TransactionEventProducer;
//import com.neobank.transaction.repository.TransactionRepository;
//import com.neobank.transaction.security.CurrentUserPrincipal;
//import com.neobank.transaction.service.impl.TransactionServiceImpl;
//import org.junit.jupiter.api.BeforeEach;
//import org.junit.jupiter.api.DisplayName;
//import org.junit.jupiter.api.Test;
//import org.junit.jupiter.api.extension.ExtendWith;
//import org.mockito.ArgumentCaptor;
//import org.mockito.InjectMocks;
//import org.mockito.Mock;
//import org.mockito.junit.jupiter.MockitoExtension;
//
//import java.math.BigDecimal;
//import java.time.LocalDateTime;
//import java.util.Optional;
//import java.util.concurrent.CompletableFuture;
//
//import static org.assertj.core.api.Assertions.*;
//import static org.mockito.ArgumentMatchers.*;
//import static org.mockito.Mockito.*;
//
//@ExtendWith(MockitoExtension.class)
//@DisplayName("TransactionService Unit Tests")
//class TransactionServiceImplTest {
//
//    @Mock private TransactionRepository transactionRepository;
//    @Mock private AccountOperationsService accountOperationsService;
//    @Mock private TransactionEventProducer transactionEventProducer;
//
//    @InjectMocks private TransactionServiceImpl transactionService;
//
//    private CurrentUserPrincipal customer;
//    private TransferRequest validRequest;
//
//    @BeforeEach
//    void setUp() {
//        customer = new CurrentUserPrincipal("customer-uuid", "cust@neobank.com", Role.CUSTOMER);
//
//        validRequest = new TransferRequest();
//        validRequest.setFromAccount("40211111111111");
//        validRequest.setToAccount("40212222222222");
//        validRequest.setAmount(new BigDecimal("100.00"));
//        validRequest.setCurrency("INR");
//    }
//
//    private AccountResponse mockAccountResponse(String accountNumber, BigDecimal balance) {
//        AccountResponse response = new AccountResponse();
//        response.setAccountNumber(accountNumber);
//        response.setBalance(balance);
//        response.setStatus("ACTIVE");
//        return response;
//    }
//
//    // ── Idempotency ──────────────────────────────────────────────────────────
//
//    @Test
//    @DisplayName("transfer: same/different accounts validation rejects identical from/to")
//    void transfer_sameAccount_throwsException() {
//        validRequest.setToAccount(validRequest.getFromAccount());
//
//        assertThatThrownBy(() -> transactionService.transfer(customer, "idem-key-1", validRequest))
//                .isInstanceOf(InvalidTransferException.class)
//                .hasMessageContaining("must be different");
//
//        verify(transactionRepository, never()).save(any());
//    }
//
//    @Test
//    @DisplayName("transfer: idempotent replay of a SUCCESS transaction returns stored result without re-calling Account Service")
//    void transfer_idempotentReplay_returnsStoredResultWithoutSideEffects() {
//        Transaction existingSuccessful = Transaction.builder()
//                .transactionRef("idem-key-2")
//                .fromAccount("40211111111111")
//                .toAccount("40212222222222")
//                .amount(new BigDecimal("100.00"))
//                .currency("INR")
//                .type(TransactionType.TRANSFER)
//                .status(TransactionStatus.SUCCESS)
//                .initiatedBy("customer-uuid")
//                .createdAt(LocalDateTime.now())
//                .build();
//
//        when(transactionRepository.findByTransactionRef("idem-key-2")).thenReturn(Optional.of(existingSuccessful));
//
//        TransactionResponse response = transactionService.transfer(customer, "idem-key-2", validRequest);
//
//        assertThat(response.getStatus()).isEqualTo(TransactionStatus.SUCCESS);
//        assertThat(response.getTransactionRef()).isEqualTo("idem-key-2");
//
//        // CRITICAL assertion: no new transaction saved, no account service calls made,
//        // no new Kafka event published — this is what "idempotent" actually means.
//        verify(transactionRepository, never()).save(any());
//        verifyNoInteractions(accountOperationsService);
//        verifyNoInteractions(transactionEventProducer);
//    }
//
//    @Test
//    @DisplayName("transfer: idempotent replay of a still-PENDING transaction throws InvalidTransferException")
//    void transfer_replayOfPendingTransaction_throwsException() {
//        Transaction pending = Transaction.builder()
//                .transactionRef("idem-key-3")
//                .status(TransactionStatus.PENDING)
//                .build();
//
//        when(transactionRepository.findByTransactionRef("idem-key-3")).thenReturn(Optional.of(pending));
//
//        assertThatThrownBy(() -> transactionService.transfer(customer, "idem-key-3", validRequest))
//                .isInstanceOf(InvalidTransferException.class)
//                .hasMessageContaining("already being processed");
//
//        verifyNoInteractions(accountOperationsService);
//    }
//
//    // ── Happy Path ────────────────────────────────────────────────────────────
//
//    @Test
//    @DisplayName("transfer: success - debits source, credits destination, marks SUCCESS, publishes event")
//    void transfer_happyPath_succeeds() {
//        when(transactionRepository.findByTransactionRef("idem-key-4")).thenReturn(Optional.empty());
//        when(transactionRepository.save(any(Transaction.class)))
//                .thenAnswer(invocation -> {
//                    Transaction t = invocation.getArgument(0);
//                    if (t.getId() == null) t.setId(1L);
//                    return t;
//                });
//
//        when(accountOperationsService.debit(eq("40211111111111"), any(), userId, role, email))
//                .thenReturn(CompletableFuture.completedFuture(
//                        mockAccountResponse("40211111111111", new BigDecimal("900.00"))));
//        when(accountOperationsService.credit(eq("40212222222222"), any()))
//                .thenReturn(CompletableFuture.completedFuture(
//                        mockAccountResponse("40212222222222", new BigDecimal("1100.00"))));
//
//        TransactionResponse response = transactionService.transfer(customer, "idem-key-4", validRequest);
//
//        assertThat(response.getStatus()).isEqualTo(TransactionStatus.SUCCESS);
//
//        verify(accountOperationsService).debit(eq("40211111111111"), any(), userId, role, email);
//        verify(accountOperationsService).credit(eq("40212222222222"), any());
//        verify(transactionEventProducer).publishTransactionEvent(argThat(event ->
//                event.getEventType().equals("TXN_SUCCESS") && event.getTransactionRef().equals("idem-key-4")
//        ));
//    }
//
//    // ── Debit Failure ────────────────────────────────────────────────────────
//
//    @Test
//    @DisplayName("transfer: debit fails - transaction marked FAILED, credit never attempted")
//    void transfer_debitFails_marksFailedWithoutCrediting() {
//        when(transactionRepository.findByTransactionRef("idem-key-5")).thenReturn(Optional.empty());
//        when(transactionRepository.save(any(Transaction.class)))
//                .thenAnswer(invocation -> invocation.getArgument(0));
//
//        CompletableFuture<AccountResponse> failedDebit = new CompletableFuture<>();
//        failedDebit.completeExceptionally(new AccountServiceUnavailableException("40211111111111"));
//        when(accountOperationsService.debit(eq("40211111111111"), any(), userId, role, email)).thenReturn(failedDebit);
//
//        TransactionResponse response = transactionService.transfer(customer, "idem-key-5", validRequest);
//
//        assertThat(response.getStatus()).isEqualTo(TransactionStatus.FAILED);
//        assertThat(response.getFailureReason()).contains("Account service unavailable");
//
//        verify(accountOperationsService, never()).credit(any(), any());
//        verify(transactionEventProducer).publishTransactionEvent(argThat(event ->
//                event.getEventType().equals("TXN_FAILED")
//        ));
//    }
//
//    // ── Credit Failure + Compensation ───────────────────────────────────────
//
//    @Test
//    @DisplayName("transfer: credit fails after successful debit - compensation reverses the debit, transaction marked FAILED")
//    void transfer_creditFailsAfterDebit_triggersCompensation() {
//        when(transactionRepository.findByTransactionRef("idem-key-6")).thenReturn(Optional.empty());
//        when(transactionRepository.save(any(Transaction.class)))
//                .thenAnswer(invocation -> invocation.getArgument(0));
//
//        when(accountOperationsService.debit(eq("40211111111111"), any(), userId, role, email))
//                .thenReturn(CompletableFuture.completedFuture(
//                        mockAccountResponse("40211111111111", new BigDecimal("900.00"))));
//
//        CompletableFuture<AccountResponse> failedCredit = new CompletableFuture<>();
//        failedCredit.completeExceptionally(new AccountServiceUnavailableException("40212222222222"));
//        when(accountOperationsService.credit(eq("40212222222222"), any())).thenReturn(failedCredit);
//
//        // The compensating reversal credit back to the SOURCE account succeeds
//        when(accountOperationsService.credit(eq("40211111111111"), any()))
//                .thenReturn(CompletableFuture.completedFuture(
//                        mockAccountResponse("40211111111111", new BigDecimal("1000.00"))));
//
//        TransactionResponse response = transactionService.transfer(customer, "idem-key-6", validRequest);
//
//        assertThat(response.getStatus()).isEqualTo(TransactionStatus.FAILED);
//        assertThat(response.getFailureReason()).contains("debit was reversed");
//
//        // Verify the compensation call actually happened: credit was called on
//        // BOTH the original destination (failed) AND the source (reversal, succeeded)
//        verify(accountOperationsService).credit(eq("40212222222222"), any());
//        verify(accountOperationsService).credit(eq("40211111111111"), any());
//    }
//
//    @Test
//    @DisplayName("transfer: credit fails AND compensation also fails - throws TransferCompensationException")
//    void transfer_creditFailsAndCompensationFails_throwsCriticalException() {
//        when(transactionRepository.findByTransactionRef("idem-key-7")).thenReturn(Optional.empty());
//        when(transactionRepository.save(any(Transaction.class)))
//                .thenAnswer(invocation -> invocation.getArgument(0));
//
//        when(accountOperationsService.debit(eq("40211111111111"), any(), userId, role, email))
//                .thenReturn(CompletableFuture.completedFuture(
//                        mockAccountResponse("40211111111111", new BigDecimal("900.00"))));
//
//        CompletableFuture<AccountResponse> failedCredit = new CompletableFuture<>();
//        failedCredit.completeExceptionally(new AccountServiceUnavailableException("40212222222222"));
//        when(accountOperationsService.credit(eq("40212222222222"), any())).thenReturn(failedCredit);
//
//        // The compensating reversal ALSO fails — worst case scenario
//        CompletableFuture<AccountResponse> failedReversal = new CompletableFuture<>();
//        failedReversal.completeExceptionally(new AccountServiceUnavailableException("40211111111111"));
//        when(accountOperationsService.credit(eq("40211111111111"), any())).thenReturn(failedReversal);
//
//        assertThatThrownBy(() -> transactionService.transfer(customer, "idem-key-7", validRequest))
//                .isInstanceOf(TransferCompensationException.class)
//                .hasMessageContaining("idem-key-7");
//    }
//
//    // ── Kafka Event Content ──────────────────────────────────────────────────
//
//    @Test
//    @DisplayName("transfer: published Kafka event contains correct transaction details")
//    void transfer_publishedEvent_containsCorrectDetails() {
//        when(transactionRepository.findByTransactionRef("idem-key-8")).thenReturn(Optional.empty());
//        when(transactionRepository.save(any(Transaction.class)))
//                .thenAnswer(invocation -> invocation.getArgument(0));
//
//        when(accountOperationsService.debit(any(), any(), userId, role, email))
//                .thenReturn(CompletableFuture.completedFuture(mockAccountResponse("40211111111111", BigDecimal.TEN)));
//        when(accountOperationsService.credit(any(), any()))
//                .thenReturn(CompletableFuture.completedFuture(mockAccountResponse("40212222222222", BigDecimal.TEN)));
//
//        transactionService.transfer(customer, "idem-key-8", validRequest);
//
//        ArgumentCaptor<com.neobank.transaction.kafka.TransactionEvent> captor =
//                ArgumentCaptor.forClass(com.neobank.transaction.kafka.TransactionEvent.class);
//        verify(transactionEventProducer).publishTransactionEvent(captor.capture());
//
//        var event = captor.getValue();
//        assertThat(event.getFromAccount()).isEqualTo("40211111111111");
//        assertThat(event.getToAccount()).isEqualTo("40212222222222");
//        assertThat(event.getAmount()).isEqualTo(new BigDecimal("100.00"));
//        assertThat(event.getInitiatedBy()).isEqualTo("customer-uuid");
//    }
//}
