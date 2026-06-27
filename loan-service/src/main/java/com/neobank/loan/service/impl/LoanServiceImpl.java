package com.neobank.loan.service.impl;

import com.neobank.loan.client.AccountServiceClient;
import com.neobank.loan.client.dto.ApiResponse;
import com.neobank.loan.client.dto.BalanceOperationRequest;
import com.neobank.loan.config.LoanProperties;
import com.neobank.loan.dto.request.ApplyLoanRequest;
import com.neobank.loan.dto.request.RejectLoanRequest;
import com.neobank.loan.dto.response.LoanResponse;
import com.neobank.loan.dto.response.PagedResponse;
import com.neobank.loan.entity.LoanApplication;
import com.neobank.loan.entity.LoanStatus;
import com.neobank.loan.entity.Role;
import com.neobank.loan.exception.DisbursementFailedException;
import com.neobank.loan.exception.LoanApplicationNotFoundException;
import com.neobank.loan.exception.UnauthorizedLoanAccessException;
import com.neobank.loan.repository.LoanApplicationRepository;
import com.neobank.loan.security.CurrentUserPrincipal;
import com.neobank.loan.service.LoanService;
import com.neobank.loan.util.EmiCalculator;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class LoanServiceImpl implements LoanService {

    private final LoanApplicationRepository loanApplicationRepository;
    private final AccountServiceClient accountServiceClient;
    private final EmiCalculator emiCalculator;
    private final LoanProperties loanProperties;

    // ── Apply ────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public LoanResponse apply(CurrentUserPrincipal currentUser, ApplyLoanRequest request) {
        BigDecimal rate = BigDecimal.valueOf(loanProperties.getInterestRatePercent().get(request.getLoanType().name()));
        BigDecimal emi = emiCalculator.calculateEmi(request.getPrincipalAmount(), rate, request.getTenureMonths());

        LoanApplication application = LoanApplication.builder()
                .applicantUuid(currentUser.getUserUuid())
                .loanType(request.getLoanType())
                .principalAmount(request.getPrincipalAmount())
                .interestRate(rate)
                .tenureMonths(request.getTenureMonths())
                .emiAmount(emi)
                .disbursementAccount(request.getDisbursementAccount())
                .status(LoanStatus.PENDING)
                .build();

        application = loanApplicationRepository.save(application);
        log.info("Loan application created: ref={}, applicant={}, type={}, principal={}",
                application.getApplicationRef(), currentUser.getUserUuid(), request.getLoanType(), request.getPrincipalAmount());

        return toResponse(application);
    }

    // ── Approve ──────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public LoanResponse approve(CurrentUserPrincipal reviewer, String applicationRef) {
        LoanApplication application = findByRefOrThrow(applicationRef);

        // transitionTo() throws IllegalLoanStateTransitionException if this
        // application isn't currently PENDING — e.g. trying to approve an
        // already-REJECTED or already-DISBURSED loan is caught right here,
        // at the domain object itself, not via a manual if-check we could
        // forget to add at some future call site.
        application.transitionTo(LoanStatus.APPROVED);
        application.setReviewedBy(reviewer.getUserUuid());
        application.setReviewedAt(LocalDateTime.now());

        application = loanApplicationRepository.save(application);
        log.info("Loan application approved: ref={}, reviewedBy={}", applicationRef, reviewer.getUserUuid());

        return toResponse(application);
    }

    // ── Reject ───────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public LoanResponse reject(CurrentUserPrincipal reviewer, String applicationRef, RejectLoanRequest request) {
        LoanApplication application = findByRefOrThrow(applicationRef);

        application.transitionTo(LoanStatus.REJECTED);
        application.setReviewedBy(reviewer.getUserUuid());
        application.setReviewedAt(LocalDateTime.now());
        application.setRejectionReason(request.getReason());

        application = loanApplicationRepository.save(application);
        log.info("Loan application rejected: ref={}, reviewedBy={}, reason={}",
                applicationRef, reviewer.getUserUuid(), request.getReason());

        return toResponse(application);
    }

    // ── Disburse ─────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public LoanResponse disburse(String applicationRef) {
        LoanApplication application = findByRefOrThrow(applicationRef);

        // Validate the transition FIRST (fails fast if not APPROVED) before
        // making any external call — no point hitting Account Service for a
        // disbursement that's illegal at the domain level anyway.
        application.transitionTo(LoanStatus.DISBURSED);

        BalanceOperationRequest creditRequest = new BalanceOperationRequest(
                application.getPrincipalAmount(),
                applicationRef + "-DISBURSEMENT"
        );

        try {
            ApiResponse<?> response = accountServiceClient.credit(application.getDisbursementAccount(), creditRequest);
            if (response == null || !response.isSuccess()) {
                throw new DisbursementFailedException(applicationRef, "Account service returned an unsuccessful response");
            }
        } catch (FeignException e) {
            log.error("Disbursement credit call failed for ref={}: {}", applicationRef, e.getMessage());
            // Status change is NOT persisted (we're still inside the @Transactional
            // method and haven't saved yet) — the loan remains APPROVED in the DB,
            // safe to retry disbursement later without re-running approval.
            throw new DisbursementFailedException(applicationRef, e.getMessage());
        }

        application.setDisbursedAt(LocalDateTime.now());
        application = loanApplicationRepository.save(application);

        log.info("Loan disbursed: ref={}, account={}, amount={}",
                applicationRef, application.getDisbursementAccount(), application.getPrincipalAmount());

        return toResponse(application);
    }

    // ── Read ─────────────────────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public LoanResponse getByReference(CurrentUserPrincipal currentUser, String applicationRef) {
        LoanApplication application = findByRefOrThrow(applicationRef);

        boolean isOwner = application.getApplicantUuid().equals(currentUser.getUserUuid());
        boolean isPrivileged = currentUser.getRole() == Role.ADMIN || currentUser.getRole() == Role.MANAGER;
        if (!isOwner && !isPrivileged) {
            throw new UnauthorizedLoanAccessException();
        }

        return toResponse(application);
    }

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<LoanResponse> getMyApplications(CurrentUserPrincipal currentUser, Pageable pageable) {
        Page<LoanApplication> page = loanApplicationRepository.findByApplicantUuid(currentUser.getUserUuid(), pageable);
        return PagedResponse.from(page.map(this::toResponse));
    }

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<LoanResponse> getPendingApplications(Pageable pageable) {
        Page<LoanApplication> page = loanApplicationRepository.findByStatus(LoanStatus.PENDING, pageable);
        return PagedResponse.from(page.map(this::toResponse));
    }

    // ── Private helpers ──────────────────────────────────────────────────────

    private LoanApplication findByRefOrThrow(String applicationRef) {
        return loanApplicationRepository.findByApplicationRef(applicationRef)
                .orElseThrow(() -> new LoanApplicationNotFoundException(applicationRef));
    }

    private LoanResponse toResponse(LoanApplication application) {
        return LoanResponse.builder()
                .applicationRef(application.getApplicationRef())
                .applicantUuid(application.getApplicantUuid())
                .loanType(application.getLoanType())
                .principalAmount(application.getPrincipalAmount())
                .interestRate(application.getInterestRate())
                .tenureMonths(application.getTenureMonths())
                .emiAmount(application.getEmiAmount())
                .disbursementAccount(application.getDisbursementAccount())
                .status(application.getStatus())
                .rejectionReason(application.getRejectionReason())
                .reviewedBy(application.getReviewedBy())
                .reviewedAt(application.getReviewedAt())
                .disbursedAt(application.getDisbursedAt())
                .createdAt(application.getCreatedAt())
                .build();
    }
}
