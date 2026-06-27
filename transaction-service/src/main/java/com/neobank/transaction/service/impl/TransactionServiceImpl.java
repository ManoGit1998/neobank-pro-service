package com.neobank.transaction.service.impl;

import com.neobank.transaction.client.AccountOperationsService;
import com.neobank.transaction.client.dto.AccountResponse;
import com.neobank.transaction.client.dto.BalanceOperationRequest;
import com.neobank.transaction.dto.request.DepositRequest;
import com.neobank.transaction.dto.request.TransferRequest;
import com.neobank.transaction.dto.response.PagedResponse;
import com.neobank.transaction.dto.response.TransactionResponse;
import com.neobank.transaction.entity.Transaction;
import com.neobank.transaction.entity.TransactionStatus;
import com.neobank.transaction.entity.TransactionType;
import com.neobank.transaction.exception.AccountServiceUnavailableException;
import com.neobank.transaction.exception.InvalidTransferException;
import com.neobank.transaction.exception.TransactionNotFoundException;
import com.neobank.transaction.exception.TransferCompensationException;
import com.neobank.transaction.kafka.TransactionEvent;
import com.neobank.transaction.kafka.TransactionEventProducer;
import com.neobank.transaction.repository.TransactionRepository;
import com.neobank.transaction.security.CurrentUserPrincipal;
import com.neobank.transaction.service.TransactionService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.util.concurrent.ExecutionException;

@Service
@RequiredArgsConstructor
@Slf4j
public class TransactionServiceImpl implements TransactionService {

    private final TransactionRepository transactionRepository;
    private final AccountOperationsService accountOperationsService;
    private final TransactionEventProducer transactionEventProducer;

    // ── Transfer (the main event) ───────────────────────────────────────────

    /**
     * Idempotency + transfer flow, end to end:
     *
     * 1. Look up by transactionRef (the client-supplied idempotency key).
     *    - If found and terminal (SUCCESS/FAILED/REVERSED): return the stored
     *      result immediately. The debit/credit already happened (or definitively
     *      didn't) — we do NOT re-execute anything. This is what makes retrying
     *      an HTTP timeout safe instead of risking a double transfer.
     *    - If found but still PENDING: another request with the same key is
     *      either mid-flight or crashed before finishing. We reject this one
     *      rather than risk concurrent double-processing (see InvalidTransferException
     *      below) — a real system might instead poll/wait briefly, but failing
     *      fast and asking the client to retry the GET is simpler and safer here.
     * 2. If not found: create a new PENDING transaction row FIRST, so the
     *    transactionRef's uniqueness is staked out in the DB before any external
     *    call happens. If this exact request is somehow fired twice concurrently,
     *    the second INSERT hits the UNIQUE constraint and fails fast.
     * 3. Debit the source account (via Feign, wrapped in circuit breaker/retry).
     * 4. Credit the destination account.
     *    - If step 4 fails after step 3 succeeded: attempt a compensating credit
     *      back to the source account (undo the debit). This is a simple manual
     *      saga compensation — not a full saga orchestrator, but the same idea.
     * 5. Mark the transaction SUCCESS or FAILED, save, and publish a Kafka event.
     */
    @Override
    @Transactional
    public TransactionResponse transfer(CurrentUserPrincipal currentUser, String idempotencyKey, TransferRequest request) {

        if (request.getFromAccount().equals(request.getToAccount())) {
            throw new InvalidTransferException("Source and destination accounts must be different");
        }

        // ── Step 1: Idempotency check ────────────────────────────────────────
        var existing = transactionRepository.findByTransactionRef(idempotencyKey);
        if (existing.isPresent()) {
            Transaction existingTxn = existing.get();
            if (existingTxn.isTerminal()) {
                log.info("Idempotent replay detected for ref={}, returning stored result without re-processing", idempotencyKey);
                return toResponse(existingTxn);
            } else {
                // Still PENDING — a concurrent request with the same key is in flight.
                throw new InvalidTransferException(
                        "A transfer with this idempotency key is already being processed. Please check its status before retrying."
                );
            }
        }

        // ── Step 2: Stake out the transactionRef with a PENDING row ──────────
        Transaction transaction = Transaction.builder()
                .transactionRef(idempotencyKey)
                .fromAccount(request.getFromAccount())
                .toAccount(request.getToAccount())
                .amount(request.getAmount())
                .currency(request.getCurrency())
                .type(TransactionType.TRANSFER)
                .status(TransactionStatus.PENDING)
                .initiatedBy(currentUser.getUserUuid())
                .build();
        transaction = transactionRepository.save(transaction);

        // ── Step 3: Debit source ─────────────────────────────────────────────
        BalanceOperationRequest debitReq = new BalanceOperationRequest(request.getAmount(), idempotencyKey);

        ServletRequestAttributes attrs =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();

        HttpServletRequest headerRequest = attrs.getRequest();

        String userId = headerRequest.getHeader("X-User-Id");
        String role = headerRequest.getHeader("X-User-Role");
        String email = headerRequest.getHeader("X-User-Email");

        try {
            waitFor(accountOperationsService.debit(request.getFromAccount(), debitReq , userId , role ,email));
        } catch (AccountServiceUnavailableException e) {
            return markFailed(transaction, "Account service unavailable during debit: " + e.getMessage());
        } catch (Exception e) {
            // Covers InsufficientFundsException / AccountNotActiveException etc.
            // surfacing from Account Service as a Feign error — see GlobalExceptionHandler
            // for how Feign error bodies get translated.
            return markFailed(transaction, "Debit failed: " + rootMessage(e));
        }

        // ── Step 4: Credit destination ───────────────────────────────────────
        BalanceOperationRequest creditReq = new BalanceOperationRequest(request.getAmount(), idempotencyKey);
        AccountResponse creditResult;
        try {
            creditResult = waitFor(accountOperationsService.credit(request.getToAccount(), creditReq, userId , role ,email));
        } catch (Exception e) {
            // Debit succeeded but credit failed — attempt compensation.
            log.error("Credit failed after successful debit for ref={}. Attempting compensation. Cause: {}",
                    idempotencyKey, rootMessage(e));
            compensateDebit(transaction, request, idempotencyKey);
            return markFailed(transaction, "Credit failed, debit was reversed: " + rootMessage(e));
        }

        // ── Step 5: Success ───────────────────────────────────────────────────
        transaction.setStatus(TransactionStatus.SUCCESS);
        transaction = transactionRepository.save(transaction);

        publishEvent(transaction, "TXN_SUCCESS");
        log.info("Transfer successful: ref={}, from={}, to={}, amount={}",
                idempotencyKey, request.getFromAccount(), request.getToAccount(), request.getAmount());

        return toResponse(transaction);
    }

    // ── Deposit (simpler — credit only, used by Manager/Admin) ─────────────

    @Override
    @Transactional
    public TransactionResponse deposit(CurrentUserPrincipal currentUser, DepositRequest request) {
        String ref = java.util.UUID.randomUUID().toString();

        Transaction transaction = Transaction.builder()
                .transactionRef(ref)
                .toAccount(request.getToAccount())
                .amount(request.getAmount())
                .currency(request.getCurrency())
                .type(TransactionType.DEPOSIT)
                .status(TransactionStatus.PENDING)
                .initiatedBy(currentUser.getUserUuid())
                .build();
        transaction = transactionRepository.save(transaction);

        ServletRequestAttributes attrs =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();

        HttpServletRequest headerRequest = attrs.getRequest();

        String userId = headerRequest.getHeader("X-User-Id");
        String role = headerRequest.getHeader("X-User-Role");
        String email = headerRequest.getHeader("X-User-Email");

        BalanceOperationRequest creditReq = new BalanceOperationRequest(request.getAmount(), ref);
        try {
            waitFor(accountOperationsService.credit(request.getToAccount(), creditReq, userId , role ,email));
        } catch (Exception e) {
            return markFailed(transaction, "Deposit failed: " + rootMessage(e));
        }

        transaction.setStatus(TransactionStatus.SUCCESS);
        transaction = transactionRepository.save(transaction);
        publishEvent(transaction, "TXN_SUCCESS");

        return toResponse(transaction);
    }

    // ── Read ─────────────────────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public TransactionResponse getByReference(String transactionRef) {
        Transaction transaction = transactionRepository.findByTransactionRef(transactionRef)
                .orElseThrow(() -> new TransactionNotFoundException(transactionRef));
        return toResponse(transaction);
    }

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<TransactionResponse> getMyTransactions(CurrentUserPrincipal currentUser, Pageable pageable) {
        Page<Transaction> page = transactionRepository.findByInitiatedBy(currentUser.getUserUuid(), pageable);
        return PagedResponse.from(page.map(this::toResponse));
    }

    // ── Private helpers ──────────────────────────────────────────────────────

    /**
     * Compensating action: credit the source account back the same amount that
     * was just debited, since the matching credit to the destination failed.
     * If THIS also fails, we're in a genuinely bad state — money has left the
     * sender's recorded balance with no successful destination AND no reversal.
     * That's surfaced as TransferCompensationException and logged at the
     * highest severity; production systems would route this to a reconciliation
     * queue / page an on-call engineer rather than just logging.
     */
    private void compensateDebit(Transaction transaction, TransferRequest request, String idempotencyKey) {

        ServletRequestAttributes attrs =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();

        HttpServletRequest headerRequest = attrs.getRequest();

        String userId = headerRequest.getHeader("X-User-Id");
        String role = headerRequest.getHeader("X-User-Role");
        String email = headerRequest.getHeader("X-User-Email");

        try {
            BalanceOperationRequest reversalReq = new BalanceOperationRequest(
                    request.getAmount(), idempotencyKey + "-REVERSAL"
            );
            waitFor(accountOperationsService.credit(request.getFromAccount(), reversalReq , userId , role ,email));
            log.info("Compensation successful: reversed debit of {} on account={} for ref={}",
                    request.getAmount(), request.getFromAccount(), idempotencyKey);
        } catch (Exception compensationError) {
            log.error("COMPENSATION FAILED for ref={}: {}", idempotencyKey, compensationError.getMessage());
            throw new TransferCompensationException(idempotencyKey, rootMessage(compensationError));
        }
    }

    private TransactionResponse markFailed(Transaction transaction, String reason) {
        transaction.setStatus(TransactionStatus.FAILED);
        transaction.setFailureReason(truncate(reason, 255));
        transaction = transactionRepository.save(transaction);
        publishEvent(transaction, "TXN_FAILED");
        log.warn("Transaction marked FAILED: ref={}, reason={}", transaction.getTransactionRef(), reason);
        return toResponse(transaction);
    }

    private void publishEvent(Transaction transaction, String eventType) {
        TransactionEvent event = TransactionEvent.builder()
                .eventType(eventType)
                .transactionRef(transaction.getTransactionRef())
                .fromAccount(transaction.getFromAccount())
                .toAccount(transaction.getToAccount())
                .amount(transaction.getAmount())
                .currency(transaction.getCurrency())
                .initiatedBy(transaction.getInitiatedBy())
                .occurredAt(LocalDateTime.now())
                .build();
        transactionEventProducer.publishTransactionEvent(event);
    }

    private <T> T waitFor(java.util.concurrent.CompletableFuture<T> future) {
        try {
            return future.get();
        } catch (ExecutionException e) {
            // Unwrap so callers see the actual cause (AccountServiceUnavailableException, etc.)
            // rather than a generic ExecutionException wrapper.
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            if (cause instanceof RuntimeException re) {
                throw re;
            }
            throw new RuntimeException(cause);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Interrupted while waiting for account service call", e);
        }
    }

    private String rootMessage(Throwable t) {
        Throwable root = t;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getMessage() != null ? root.getMessage() : root.getClass().getSimpleName();
    }

    private String truncate(String s, int maxLen) {
        if (s == null) return null;
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }

    private TransactionResponse toResponse(Transaction transaction) {
        return TransactionResponse.builder()
                .transactionRef(transaction.getTransactionRef())
                .fromAccount(transaction.getFromAccount())
                .toAccount(transaction.getToAccount())
                .amount(transaction.getAmount())
                .currency(transaction.getCurrency())
                .type(transaction.getType())
                .status(transaction.getStatus())
                .failureReason(transaction.getFailureReason())
                .createdAt(transaction.getCreatedAt())
                .build();
    }
}
