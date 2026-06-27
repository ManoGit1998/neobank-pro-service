package com.neobank.loan;

import com.neobank.loan.client.AccountServiceClient;
import com.neobank.loan.client.dto.AccountResponse;
import com.neobank.loan.client.dto.ApiResponse;
import com.neobank.loan.config.LoanProperties;
import com.neobank.loan.dto.request.ApplyLoanRequest;
import com.neobank.loan.dto.request.RejectLoanRequest;
import com.neobank.loan.dto.response.LoanResponse;
import com.neobank.loan.entity.LoanApplication;
import com.neobank.loan.entity.LoanStatus;
import com.neobank.loan.entity.LoanType;
import com.neobank.loan.entity.Role;
import com.neobank.loan.exception.DisbursementFailedException;
import com.neobank.loan.exception.IllegalLoanStateTransitionException;
import com.neobank.loan.exception.UnauthorizedLoanAccessException;
import com.neobank.loan.repository.LoanApplicationRepository;
import com.neobank.loan.security.CurrentUserPrincipal;
import com.neobank.loan.service.impl.LoanServiceImpl;
import com.neobank.loan.util.EmiCalculator;
import feign.FeignException;
import feign.Request;
import feign.RequestTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("LoanService Unit Tests")
class LoanServiceImplTest {

    @Mock private LoanApplicationRepository loanApplicationRepository;
    @Mock private AccountServiceClient accountServiceClient;

    private LoanServiceImpl loanService;

    private CurrentUserPrincipal customer;
    private CurrentUserPrincipal manager;

    @BeforeEach
    void setUp() {
        LoanProperties loanProperties = new LoanProperties();
        Map<String, Double> rates = new HashMap<>();
        rates.put("PERSONAL", 12.5);
        rates.put("HOME", 8.5);
        rates.put("VEHICLE", 9.5);
        rates.put("EDUCATION", 7.5);
        loanProperties.setInterestRatePercent(rates);
        loanProperties.setMaxTenureMonths(360);

        loanService = new LoanServiceImpl(loanApplicationRepository, accountServiceClient, new EmiCalculator(), loanProperties);

        customer = new CurrentUserPrincipal("customer-uuid-1", "cust@neobank.com", Role.CUSTOMER);
        manager = new CurrentUserPrincipal("manager-uuid-1", "mgr@neobank.com", Role.MANAGER);
    }

    private LoanApplication buildPendingApplication() {
        return LoanApplication.builder()
                .id(1L)
                .applicationRef("app-ref-1")
                .applicantUuid("customer-uuid-1")
                .loanType(LoanType.PERSONAL)
                .principalAmount(new BigDecimal("50000.00"))
                .interestRate(new BigDecimal("12.5"))
                .tenureMonths(24)
                .emiAmount(new BigDecimal("2350.00"))
                .disbursementAccount("40211111111111")
                .status(LoanStatus.PENDING)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
    }

    // ── Apply ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("apply: creates a PENDING application with a correctly calculated EMI")
    void apply_createsApplicationWithCalculatedEmi() {
        ApplyLoanRequest request = new ApplyLoanRequest();
        request.setLoanType(LoanType.PERSONAL);
        request.setPrincipalAmount(new BigDecimal("100000"));
        request.setTenureMonths(12);
        request.setDisbursementAccount("40211111111111");

        when(loanApplicationRepository.save(any(LoanApplication.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        LoanResponse response = loanService.apply(customer, request);

        assertThat(response.getStatus()).isEqualTo(LoanStatus.PENDING);
        assertThat(response.getInterestRate()).isEqualByComparingTo(new BigDecimal("12.5"));
        assertThat(response.getEmiAmount()).isGreaterThan(BigDecimal.ZERO);
    }

    // ── Approve ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("approve: PENDING application transitions to APPROVED and records reviewer")
    void approve_pendingApplication_succeeds() {
        LoanApplication pending = buildPendingApplication();
        when(loanApplicationRepository.findByApplicationRef("app-ref-1")).thenReturn(Optional.of(pending));
        when(loanApplicationRepository.save(any(LoanApplication.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        LoanResponse response = loanService.approve(manager, "app-ref-1");

        assertThat(response.getStatus()).isEqualTo(LoanStatus.APPROVED);
        assertThat(response.getReviewedBy()).isEqualTo("manager-uuid-1");
        assertThat(response.getReviewedAt()).isNotNull();
    }

    @Test
    @DisplayName("approve: already-APPROVED application throws IllegalLoanStateTransitionException")
    void approve_alreadyApproved_throwsException() {
        LoanApplication approved = buildPendingApplication();
        approved.setStatus(LoanStatus.APPROVED);
        when(loanApplicationRepository.findByApplicationRef("app-ref-1")).thenReturn(Optional.of(approved));

        assertThatThrownBy(() -> loanService.approve(manager, "app-ref-1"))
                .isInstanceOf(IllegalLoanStateTransitionException.class);

        verify(loanApplicationRepository, never()).save(any());
    }

    @Test
    @DisplayName("approve: REJECTED application cannot be approved")
    void approve_rejectedApplication_throwsException() {
        LoanApplication rejected = buildPendingApplication();
        rejected.setStatus(LoanStatus.REJECTED);
        when(loanApplicationRepository.findByApplicationRef("app-ref-1")).thenReturn(Optional.of(rejected));

        assertThatThrownBy(() -> loanService.approve(manager, "app-ref-1"))
                .isInstanceOf(IllegalLoanStateTransitionException.class);
    }

    // ── Reject ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("reject: PENDING application transitions to REJECTED with reason recorded")
    void reject_pendingApplication_succeeds() {
        LoanApplication pending = buildPendingApplication();
        when(loanApplicationRepository.findByApplicationRef("app-ref-1")).thenReturn(Optional.of(pending));
        when(loanApplicationRepository.save(any(LoanApplication.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        RejectLoanRequest request = new RejectLoanRequest();
        request.setReason("Insufficient income documentation");

        LoanResponse response = loanService.reject(manager, "app-ref-1", request);

        assertThat(response.getStatus()).isEqualTo(LoanStatus.REJECTED);
        assertThat(response.getRejectionReason()).isEqualTo("Insufficient income documentation");
    }

    @Test
    @DisplayName("reject: DISBURSED application cannot be rejected (terminal state)")
    void reject_disbursedApplication_throwsException() {
        LoanApplication disbursed = buildPendingApplication();
        disbursed.setStatus(LoanStatus.DISBURSED);
        when(loanApplicationRepository.findByApplicationRef("app-ref-1")).thenReturn(Optional.of(disbursed));

        RejectLoanRequest request = new RejectLoanRequest();
        request.setReason("Too late");

        assertThatThrownBy(() -> loanService.reject(manager, "app-ref-1", request))
                .isInstanceOf(IllegalLoanStateTransitionException.class);
    }

    // ── Disburse ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("disburse: APPROVED application credits the account and transitions to DISBURSED")
    void disburse_approvedApplication_succeeds() {
        LoanApplication approved = buildPendingApplication();
        approved.setStatus(LoanStatus.APPROVED);
        when(loanApplicationRepository.findByApplicationRef("app-ref-1")).thenReturn(Optional.of(approved));
        when(loanApplicationRepository.save(any(LoanApplication.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ApiResponse<AccountResponse> creditResponse = new ApiResponse<>();
        creditResponse.setSuccess(true);
        when(accountServiceClient.credit(eq("40211111111111"), any())).thenReturn(creditResponse);

        LoanResponse response = loanService.disburse("app-ref-1");

        assertThat(response.getStatus()).isEqualTo(LoanStatus.DISBURSED);
        assertThat(response.getDisbursedAt()).isNotNull();
        verify(accountServiceClient).credit(eq("40211111111111"), any());
    }

    @Test
    @DisplayName("disburse: PENDING (not yet approved) application cannot be disbursed")
    void disburse_pendingApplication_throwsExceptionWithoutCallingAccountService() {
        LoanApplication pending = buildPendingApplication();
        when(loanApplicationRepository.findByApplicationRef("app-ref-1")).thenReturn(Optional.of(pending));

        assertThatThrownBy(() -> loanService.disburse("app-ref-1"))
                .isInstanceOf(IllegalLoanStateTransitionException.class);

        // The whole point of validating the transition FIRST: Account Service
        // is never even called for an illegal disbursement attempt.
        verifyNoInteractions(accountServiceClient);
    }

    @Test
    @DisplayName("disburse: Account Service failure throws DisbursementFailedException, loan stays APPROVED")
    void disburse_accountServiceFails_throwsExceptionAndDoesNotPersistDisbursedStatus() {
        LoanApplication approved = buildPendingApplication();
        approved.setStatus(LoanStatus.APPROVED);
        when(loanApplicationRepository.findByApplicationRef("app-ref-1")).thenReturn(Optional.of(approved));

        Request feignRequest = Request.create(Request.HttpMethod.POST, "/api/v1/accounts/x/credit",
                Map.of(), null, new RequestTemplate());
        feign.Response feignResponse = feign.Response.builder()
                .status(503)
                .reason("Service Unavailable")
                .request(feignRequest)
                .headers(Map.of())
                .build();
        FeignException feignException = FeignException.errorStatus("credit", feignResponse);
        when(accountServiceClient.credit(anyString(), any())).thenThrow(feignException);

        assertThatThrownBy(() -> loanService.disburse("app-ref-1"))
                .isInstanceOf(DisbursementFailedException.class);

        // save() must NEVER be called with DISBURSED status persisted —
        // the in-memory entity's status field may have flipped via transitionTo()
        // before the Feign call, but since save() never executes after the
        // exception, the DB-persisted state remains APPROVED.
        verify(loanApplicationRepository, never()).save(any());
    }

    // ── Read / Ownership ─────────────────────────────────────────────────────

    @Test
    @DisplayName("getByReference: owner can view their own application")
    void getByReference_owner_succeeds() {
        LoanApplication pending = buildPendingApplication();
        when(loanApplicationRepository.findByApplicationRef("app-ref-1")).thenReturn(Optional.of(pending));

        LoanResponse response = loanService.getByReference(customer, "app-ref-1");
        assertThat(response.getApplicationRef()).isEqualTo("app-ref-1");
    }

    @Test
    @DisplayName("getByReference: non-owner customer is denied access")
    void getByReference_nonOwner_throwsException() {
        LoanApplication pending = buildPendingApplication();
        when(loanApplicationRepository.findByApplicationRef("app-ref-1")).thenReturn(Optional.of(pending));

        CurrentUserPrincipal otherCustomer = new CurrentUserPrincipal("other-uuid", "other@neobank.com", Role.CUSTOMER);

        assertThatThrownBy(() -> loanService.getByReference(otherCustomer, "app-ref-1"))
                .isInstanceOf(UnauthorizedLoanAccessException.class);
    }

    @Test
    @DisplayName("getByReference: MANAGER can view any application regardless of ownership")
    void getByReference_manager_succeeds() {
        LoanApplication pending = buildPendingApplication();
        when(loanApplicationRepository.findByApplicationRef("app-ref-1")).thenReturn(Optional.of(pending));

        LoanResponse response = loanService.getByReference(manager, "app-ref-1");
        assertThat(response.getApplicationRef()).isEqualTo("app-ref-1");
    }
}
