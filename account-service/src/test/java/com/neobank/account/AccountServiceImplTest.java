package com.neobank.account;

import com.neobank.account.dto.request.BalanceOperationRequest;
import com.neobank.account.dto.request.CreateAccountRequest;
import com.neobank.account.dto.request.UpdateStatusRequest;
import com.neobank.account.dto.response.AccountResponse;
import com.neobank.account.entity.AccountStatus;
import com.neobank.account.entity.AccountType;
import com.neobank.account.entity.BankAccount;
import com.neobank.account.entity.Role;
import com.neobank.account.exception.AccountNotActiveException;
import com.neobank.account.exception.AccountNotFoundException;
import com.neobank.account.exception.InsufficientFundsException;
import com.neobank.account.exception.UnauthorizedAccountAccessException;
import com.neobank.account.repository.BankAccountRepository;
import com.neobank.account.security.CurrentUserPrincipal;
import com.neobank.account.service.impl.AccountServiceImpl;
import com.neobank.account.util.AccountNumberGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("AccountService Unit Tests")
class AccountServiceImplTest {

    @Mock private BankAccountRepository bankAccountRepository;
    @Mock private AccountNumberGenerator accountNumberGenerator;

    @InjectMocks private AccountServiceImpl accountService;

    private BankAccount mockAccount;
    private CurrentUserPrincipal ownerUser;
    private CurrentUserPrincipal otherUser;
    private CurrentUserPrincipal adminUser;

    @BeforeEach
    void setUp() {
        mockAccount = BankAccount.builder()
                .id(1L)
                .accountNumber("40211234567890")
                .userUuid("owner-uuid")
                .accountType(AccountType.SAVINGS)
                .balance(new BigDecimal("1000.00"))
                .currency("INR")
                .status(AccountStatus.ACTIVE)
                .version(0L)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();

        ownerUser = new CurrentUserPrincipal("owner-uuid", "owner@neobank.com", Role.CUSTOMER);
        otherUser = new CurrentUserPrincipal("other-uuid", "other@neobank.com", Role.CUSTOMER);
        adminUser = new CurrentUserPrincipal("admin-uuid", "admin@neobank.com", Role.ADMIN);
    }

    // ── Create Account ───────────────────────────────────────────────────────

    @Test
    @DisplayName("createAccount: generates unique account number and saves with zero balance")
    void createAccount_success() {
        CreateAccountRequest request = new CreateAccountRequest();
        request.setAccountType(AccountType.SAVINGS);
        request.setCurrency("INR");

        when(accountNumberGenerator.generate()).thenReturn("40219999999999");
        when(bankAccountRepository.existsByAccountNumber("40219999999999")).thenReturn(false);
        when(bankAccountRepository.save(any(BankAccount.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AccountResponse response = accountService.createAccount(ownerUser, request);

        assertThat(response.getAccountNumber()).isEqualTo("40219999999999");
        assertThat(response.getBalance()).isEqualTo(BigDecimal.ZERO);
        assertThat(response.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(response.getUserUuid()).isEqualTo("owner-uuid");
    }

    @Test
    @DisplayName("createAccount: retries account number generation on collision")
    void createAccount_retriesOnCollision() {
        CreateAccountRequest request = new CreateAccountRequest();
        request.setAccountType(AccountType.CURRENT);
        request.setCurrency("INR");

        when(accountNumberGenerator.generate())
                .thenReturn("40211111111111")   // collides
                .thenReturn("40212222222222");  // unique

        when(bankAccountRepository.existsByAccountNumber("40211111111111")).thenReturn(true);
        when(bankAccountRepository.existsByAccountNumber("40212222222222")).thenReturn(false);
        when(bankAccountRepository.save(any(BankAccount.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AccountResponse response = accountService.createAccount(ownerUser, request);

        assertThat(response.getAccountNumber()).isEqualTo("40212222222222");
        verify(accountNumberGenerator, times(2)).generate();
    }

    // ── Get Account By Id — Ownership Checks ────────────────────────────────

    @Test
    @DisplayName("getAccountById: owner can access their own account")
    void getAccountById_owner_succeeds() {
        when(bankAccountRepository.findById(1L)).thenReturn(Optional.of(mockAccount));

        AccountResponse response = accountService.getAccountById(ownerUser, 1L);

        assertThat(response.getAccountNumber()).isEqualTo("40211234567890");
    }

    @Test
    @DisplayName("getAccountById: non-owner customer is denied access")
    void getAccountById_nonOwner_throwsException() {
        when(bankAccountRepository.findById(1L)).thenReturn(Optional.of(mockAccount));

        assertThatThrownBy(() -> accountService.getAccountById(otherUser, 1L))
                .isInstanceOf(UnauthorizedAccountAccessException.class);
    }

    @Test
    @DisplayName("getAccountById: ADMIN can access any account regardless of ownership")
    void getAccountById_admin_succeeds() {
        when(bankAccountRepository.findById(1L)).thenReturn(Optional.of(mockAccount));

        AccountResponse response = accountService.getAccountById(adminUser, 1L);

        assertThat(response.getAccountNumber()).isEqualTo("40211234567890");
    }

    @Test
    @DisplayName("getAccountById: non-existent account throws AccountNotFoundException")
    void getAccountById_notFound_throwsException() {
        when(bankAccountRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> accountService.getAccountById(ownerUser, 999L))
                .isInstanceOf(AccountNotFoundException.class);
    }

    // ── Debit ─────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("debit: success - sufficient balance reduces balance correctly")
    void debit_sufficientBalance_succeeds() {
        BalanceOperationRequest request = new BalanceOperationRequest();
        request.setAmount(new BigDecimal("300.00"));
        request.setReference("txn-ref-001");

        when(bankAccountRepository.findByAccountNumber("40211234567890")).thenReturn(Optional.of(mockAccount));
        when(bankAccountRepository.save(any(BankAccount.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AccountResponse response = accountService.debit("40211234567890", request);

        assertThat(response.getBalance()).isEqualTo(new BigDecimal("700.00"));
    }

    @Test
    @DisplayName("debit: insufficient balance throws InsufficientFundsException")
    void debit_insufficientBalance_throwsException() {
        BalanceOperationRequest request = new BalanceOperationRequest();
        request.setAmount(new BigDecimal("5000.00"));   // more than the 1000 balance
        request.setReference("txn-ref-002");

        when(bankAccountRepository.findByAccountNumber("40211234567890")).thenReturn(Optional.of(mockAccount));

        assertThatThrownBy(() -> accountService.debit("40211234567890", request))
                .isInstanceOf(InsufficientFundsException.class);

        verify(bankAccountRepository, never()).save(any());
    }

    @Test
    @DisplayName("debit: frozen account throws AccountNotActiveException")
    void debit_frozenAccount_throwsException() {
        mockAccount.setStatus(AccountStatus.FROZEN);

        BalanceOperationRequest request = new BalanceOperationRequest();
        request.setAmount(new BigDecimal("100.00"));
        request.setReference("txn-ref-003");

        when(bankAccountRepository.findByAccountNumber("40211234567890")).thenReturn(Optional.of(mockAccount));

        assertThatThrownBy(() -> accountService.debit("40211234567890", request))
                .isInstanceOf(AccountNotActiveException.class);

        verify(bankAccountRepository, never()).save(any());
    }

    // ── Credit ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("credit: success - increases balance correctly")
    void credit_success() {
        BalanceOperationRequest request = new BalanceOperationRequest();
        request.setAmount(new BigDecimal("500.00"));
        request.setReference("txn-ref-004");

        when(bankAccountRepository.findByAccountNumber("40211234567890")).thenReturn(Optional.of(mockAccount));
        when(bankAccountRepository.save(any(BankAccount.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AccountResponse response = accountService.credit("40211234567890", request);

        assertThat(response.getBalance()).isEqualTo(new BigDecimal("1500.00"));
    }

    @Test
    @DisplayName("credit: closed account throws AccountNotActiveException")
    void credit_closedAccount_throwsException() {
        mockAccount.setStatus(AccountStatus.CLOSED);

        BalanceOperationRequest request = new BalanceOperationRequest();
        request.setAmount(new BigDecimal("100.00"));
        request.setReference("txn-ref-005");

        when(bankAccountRepository.findByAccountNumber("40211234567890")).thenReturn(Optional.of(mockAccount));

        assertThatThrownBy(() -> accountService.credit("40211234567890", request))
                .isInstanceOf(AccountNotActiveException.class);
    }

    // ── Update Status ────────────────────────────────────────────────────────

    @Test
    @DisplayName("updateStatus: successfully freezes an active account")
    void updateStatus_freeze_succeeds() {
        UpdateStatusRequest request = new UpdateStatusRequest();
        request.setStatus(AccountStatus.FROZEN);
        request.setReason("Suspicious activity");

        when(bankAccountRepository.findById(1L)).thenReturn(Optional.of(mockAccount));
        when(bankAccountRepository.save(any(BankAccount.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AccountResponse response = accountService.updateStatus(1L, request);

        assertThat(response.getStatus()).isEqualTo(AccountStatus.FROZEN);
    }

    // ── Get My Accounts ───────────────────────────────────────────────────────

    @Test
    @DisplayName("getMyAccounts: returns only accounts belonging to the current user")
    void getMyAccounts_returnsOwnedAccounts() {
        when(bankAccountRepository.findByUserUuid("owner-uuid")).thenReturn(List.of(mockAccount));

        List<AccountResponse> result = accountService.getMyAccounts(ownerUser);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getUserUuid()).isEqualTo("owner-uuid");
    }
}
