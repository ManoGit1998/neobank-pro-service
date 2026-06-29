package com.neobank.transaction.client;

import com.neobank.transaction.client.dto.AccountResponse;
import com.neobank.transaction.client.dto.ApiResponse;
import com.neobank.transaction.client.dto.BalanceOperationRequest;
import com.neobank.transaction.exception.AccountServiceUnavailableException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import io.github.resilience4j.timelimiter.annotation.TimeLimiter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;

/**
 * Thin wrapper around AccountServiceClient (the raw Feign interface) that adds
 * Resilience4j's circuit breaker + retry + time limiter. Kept as a separate
 * class from AccountServiceClient because Resilience4j's @CircuitBreaker
 * annotation needs a Spring-proxied bean method call (AOP) — annotating
 * methods directly on a Feign @FeignClient interface does not reliably apply
 * the same way, so the indirection here is intentional, not accidental complexity.
 *
 * @TimeLimiter requires the underlying method to return a CompletableFuture
 * — hence the wrapping below, executed on Resilience4j's bulkhead thread pool.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AccountOperationsService {

    private final AccountServiceClient accountServiceClient;

    private static final String CB_INSTANCE = "accountService";

    @CircuitBreaker(name = CB_INSTANCE, fallbackMethod = "debitFallback")
    @Retry(name = CB_INSTANCE)
    @TimeLimiter(name = CB_INSTANCE)
    public CompletableFuture<AccountResponse> debit(String accountNumber, BalanceOperationRequest request, String userId, String role, String email) {
        return CompletableFuture.supplyAsync(() -> {
            ApiResponse<AccountResponse> response = accountServiceClient.debit(accountNumber , userId,
                    role,
                    email, request);
            return response.getData();
        });
    }

    @CircuitBreaker(name = CB_INSTANCE, fallbackMethod = "creditFallback")
    @Retry(name = CB_INSTANCE)
    @TimeLimiter(name = CB_INSTANCE)
    public CompletableFuture<AccountResponse> credit(String accountNumber, BalanceOperationRequest request, String userId, String role, String email) {
        return CompletableFuture.supplyAsync(() -> {
            ApiResponse<AccountResponse> response = accountServiceClient.credit(accountNumber,userId,
                    role,
                    email, request);
            return response.getData();
        });
    }

    // ── Fallback methods ─────────────────────────────────────────────────────
    // Signature must match the original + an extra Throwable parameter.
    // These never silently swallow the failure — they throw a typed exception
    // so the caller (TransactionServiceImpl) can react appropriately (e.g.
    // mark the transaction FAILED and attempt compensation if needed).

    private CompletableFuture<AccountResponse> debitFallback(String accountNumber, BalanceOperationRequest request, Throwable t) {
        log.error("Circuit breaker fallback triggered for DEBIT on account={}: {}", accountNumber, t.getMessage());
        return CompletableFuture.failedFuture(new AccountServiceUnavailableException(accountNumber));
    }

    private CompletableFuture<AccountResponse> creditFallback(String accountNumber, BalanceOperationRequest request, Throwable t) {
        log.error("Circuit breaker fallback triggered for CREDIT on account={}: {}", accountNumber, t.getMessage());
        return CompletableFuture.failedFuture(new AccountServiceUnavailableException(accountNumber));
    }

}
