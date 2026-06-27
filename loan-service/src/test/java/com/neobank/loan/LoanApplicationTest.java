package com.neobank.loan;

import com.neobank.loan.entity.LoanApplication;
import com.neobank.loan.entity.LoanStatus;
import com.neobank.loan.entity.LoanType;
import com.neobank.loan.exception.IllegalLoanStateTransitionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("LoanApplication Entity Unit Tests")
class LoanApplicationTest {

    private LoanApplication application;

    @BeforeEach
    void setUp() {
        application = LoanApplication.builder()
                .applicationRef("test-app-ref-1")
                .applicantUuid("applicant-uuid-1")
                .loanType(LoanType.PERSONAL)
                .principalAmount(new BigDecimal("50000.00"))
                .interestRate(new BigDecimal("12.5"))
                .tenureMonths(24)
                .emiAmount(new BigDecimal("2350.00"))
                .disbursementAccount("40211111111111")
                .status(LoanStatus.PENDING)
                .build();
    }

    @Test
    @DisplayName("transitionTo: legal transition (PENDING -> APPROVED) updates status")
    void transitionTo_legalTransition_updatesStatus() {
        application.transitionTo(LoanStatus.APPROVED);
        assertThat(application.getStatus()).isEqualTo(LoanStatus.APPROVED);
    }

    @Test
    @DisplayName("transitionTo: illegal transition (PENDING -> DISBURSED) throws and leaves status unchanged")
    void transitionTo_illegalTransition_throwsAndLeavesStatusUnchanged() {
        assertThatThrownBy(() -> application.transitionTo(LoanStatus.DISBURSED))
                .isInstanceOf(IllegalLoanStateTransitionException.class)
                .hasMessageContaining("test-app-ref-1")
                .hasMessageContaining("PENDING")
                .hasMessageContaining("DISBURSED");

        // CRITICAL: status must remain PENDING after a failed transition attempt —
        // the exception being thrown is not enough on its own; the entity must
        // not have been partially mutated.
        assertThat(application.getStatus()).isEqualTo(LoanStatus.PENDING);
    }

    @Test
    @DisplayName("transitionTo: cannot transition out of a terminal state (REJECTED)")
    void transitionTo_fromTerminalState_throws() {
        application.transitionTo(LoanStatus.REJECTED);

        assertThatThrownBy(() -> application.transitionTo(LoanStatus.APPROVED))
                .isInstanceOf(IllegalLoanStateTransitionException.class);

        assertThat(application.getStatus()).isEqualTo(LoanStatus.REJECTED);
    }

    @Test
    @DisplayName("transitionTo: full legal lifecycle PENDING -> APPROVED -> DISBURSED succeeds end to end")
    void transitionTo_fullLifecycle_succeeds() {
        application.transitionTo(LoanStatus.APPROVED);
        assertThat(application.getStatus()).isEqualTo(LoanStatus.APPROVED);

        application.transitionTo(LoanStatus.DISBURSED);
        assertThat(application.getStatus()).isEqualTo(LoanStatus.DISBURSED);
    }
}
