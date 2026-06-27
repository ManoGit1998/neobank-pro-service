package com.neobank.account.service.impl;

import com.neobank.account.dto.request.BalanceOperationRequest;
import com.neobank.account.dto.request.CreateAccountRequest;
import com.neobank.account.dto.request.UpdateStatusRequest;
import com.neobank.account.dto.response.AccountResponse;
import com.neobank.account.dto.response.PagedResponse;
import com.neobank.account.entity.AccountStatus;
import com.neobank.account.entity.BankAccount;
import com.neobank.account.entity.Role;
import com.neobank.account.exception.*;
import com.neobank.account.repository.BankAccountRepository;
import com.neobank.account.security.CurrentUserPrincipal;
import com.neobank.account.service.AccountService;
import com.neobank.account.util.AccountNumberGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class AccountServiceImpl implements AccountService {

    private final BankAccountRepository bankAccountRepository;
    private final AccountNumberGenerator accountNumberGenerator;

    private static final int MAX_ACCOUNT_NUMBER_RETRIES = 5;

    // ── Create ───────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public AccountResponse createAccount(CurrentUserPrincipal currentUser, CreateAccountRequest request) {
        String accountNumber = generateUniqueAccountNumber();

        BankAccount account = BankAccount.builder()
                .accountNumber(accountNumber)
                .userUuid(currentUser.getUserUuid())
                .accountType(request.getAccountType())
                .balance(BigDecimal.ZERO)
                .currency(request.getCurrency() != null ? request.getCurrency() : "INR")
                .status(AccountStatus.ACTIVE)
                .build();

        account = bankAccountRepository.save(account);
        log.info("Account created: accountNumber={}, userUuid={}", account.getAccountNumber(), currentUser.getUserUuid());

        return toResponse(account);
    }

    // ── Read ─────────────────────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<AccountResponse> getMyAccounts(CurrentUserPrincipal currentUser) {
        return bankAccountRepository.findByUserUuid(currentUser.getUserUuid())
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public AccountResponse getAccountById(CurrentUserPrincipal currentUser, Long accountId) {
        BankAccount account = bankAccountRepository.findById(accountId)
                .orElseThrow(() -> new AccountNotFoundException(String.valueOf(accountId)));

        enforceOwnershipOrPrivileged(currentUser, account);
        return toResponse(account);
    }

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<AccountResponse> getAllAccounts(Pageable pageable) {
        // Authorization for this endpoint is enforced at the controller level via
        // @PreAuthorize("hasAnyRole('ADMIN','MANAGER')") — by the time we're here,
        // the caller is already known to be privileged.
        Page<BankAccount> page = bankAccountRepository.findAll(pageable);
        return PagedResponse.from(page.map(this::toResponse));
    }

    // ── Status Update ────────────────────────────────────────────────────────

    @Override
    @Transactional
    public AccountResponse updateStatus(Long accountId, UpdateStatusRequest request) {
        BankAccount account = bankAccountRepository.findById(accountId)
                .orElseThrow(() -> new AccountNotFoundException(String.valueOf(accountId)));

        AccountStatus previousStatus = account.getStatus();
        account.setStatus(request.getStatus());
        account = bankAccountRepository.save(account);

        log.info("Account status changed: accountNumber={}, {} -> {}, reason={}",
                account.getAccountNumber(), previousStatus, request.getStatus(), request.getReason());

        return toResponse(account);
    }

    // ── Debit / Credit (internal, used by Transaction Service) ────────────────

    /**
     * @Retryable here handles the optimistic-lock collision case: if two requests
     * try to update the same account's balance at nearly the same instant, the
     * @Version check on save() fails for the loser with an
     * ObjectOptimisticLockingFailureException. Rather than surfacing that
     * immediately as an error, we re-read the (now updated) row and retry the
     * debit up to 3 times with a short backoff — transparent to the caller
     * unless contention is genuinely pathological.
     */
    @Override
    @Transactional
    @Retryable(
        retryFor = ObjectOptimisticLockingFailureException.class,
        maxAttempts = 3,
        backoff = @Backoff(delay = 100, multiplier = 2)
    )
    public AccountResponse debit(String accountNumber, BalanceOperationRequest request) {
        BankAccount account = bankAccountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException(accountNumber));

        if (!account.isActive()) {
            throw new AccountNotActiveException(accountNumber, account.getStatus());
        }
        if (!account.hasSufficientBalance(request.getAmount())) {
            throw new InsufficientFundsException(accountNumber);
        }

        account.debit(request.getAmount());

        try {
            account = bankAccountRepository.save(account);
        } catch (ObjectOptimisticLockingFailureException e) {
            log.warn("Optimistic lock conflict on debit for account={}, will retry: {}", accountNumber, e.getMessage());
            throw e;   // re-thrown so @Retryable can catch and retry
        }

        log.info("Debited {} from account={}, ref={}", request.getAmount(), accountNumber, request.getReference());
        return toResponse(account);
    }

    @Override
    @Transactional
    @Retryable(
        retryFor = ObjectOptimisticLockingFailureException.class,
        maxAttempts = 3,
        backoff = @Backoff(delay = 100, multiplier = 2)
    )
    public AccountResponse credit(String accountNumber, BalanceOperationRequest request) {
        BankAccount account = bankAccountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException(accountNumber));

        if (!account.isActive()) {
            throw new AccountNotActiveException(accountNumber, account.getStatus());
        }

        account.credit(request.getAmount());

        try {
            account = bankAccountRepository.save(account);
        } catch (ObjectOptimisticLockingFailureException e) {
            log.warn("Optimistic lock conflict on credit for account={}, will retry: {}", accountNumber, e.getMessage());
            throw e;
        }

        log.info("Credited {} to account={}, ref={}", request.getAmount(), accountNumber, request.getReference());
        return toResponse(account);
    }

    // ── Private helpers ──────────────────────────────────────────────────────

    private void enforceOwnershipOrPrivileged(CurrentUserPrincipal currentUser, BankAccount account) {
        boolean isOwner = account.getUserUuid().equals(currentUser.getUserUuid());
        boolean isPrivileged = currentUser.getRole() == Role.ADMIN || currentUser.getRole() == Role.MANAGER;

        if (!isOwner && !isPrivileged) {
            throw new UnauthorizedAccountAccessException();
        }
    }

    private String generateUniqueAccountNumber() {
        for (int attempt = 0; attempt < MAX_ACCOUNT_NUMBER_RETRIES; attempt++) {
            String candidate = accountNumberGenerator.generate();
            if (!bankAccountRepository.existsByAccountNumber(candidate)) {
                return candidate;
            }
        }
        // Astronomically unlikely with 10^10 keyspace, but fail loudly rather than
        // silently looping forever or returning a non-unique number.
        throw new AccountException("Failed to generate a unique account number after " + MAX_ACCOUNT_NUMBER_RETRIES + " attempts");
    }

    private AccountResponse toResponse(BankAccount account) {
        return AccountResponse.builder()
                .id(account.getId())
                .accountNumber(account.getAccountNumber())
                .userUuid(account.getUserUuid())
                .accountType(account.getAccountType())
                .balance(account.getBalance())
                .currency(account.getCurrency())
                .status(account.getStatus())
                .createdAt(account.getCreatedAt())
                .build();
    }
}
