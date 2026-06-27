package com.neobank.loan;

import com.neobank.loan.entity.LoanStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Exhaustively tests every cell of the 4x4 state transition matrix — not just
 * the happy paths. This is the test that actually proves the state machine
 * design works, independent of any Spring wiring, database, or HTTP layer.
 */
@DisplayName("LoanStatus State Machine Unit Tests")
class LoanStatusTest {

    // ── Legal Transitions ────────────────────────────────────────────────────

    @Test
    @DisplayName("PENDING can transition to APPROVED")
    void pending_canTransitionTo_approved() {
        assertThat(LoanStatus.PENDING.canTransitionTo(LoanStatus.APPROVED)).isTrue();
    }

    @Test
    @DisplayName("PENDING can transition to REJECTED")
    void pending_canTransitionTo_rejected() {
        assertThat(LoanStatus.PENDING.canTransitionTo(LoanStatus.REJECTED)).isTrue();
    }

    @Test
    @DisplayName("APPROVED can transition to DISBURSED")
    void approved_canTransitionTo_disbursed() {
        assertThat(LoanStatus.APPROVED.canTransitionTo(LoanStatus.DISBURSED)).isTrue();
    }

    @Test
    @DisplayName("APPROVED can transition to REJECTED (e.g. compliance hold after approval)")
    void approved_canTransitionTo_rejected() {
        assertThat(LoanStatus.APPROVED.canTransitionTo(LoanStatus.REJECTED)).isTrue();
    }

    // ── Illegal Transitions — the exhaustive negative matrix ────────────────

    static Stream<Arguments> illegalTransitions() {
        return Stream.of(
                // PENDING cannot skip straight to DISBURSED
                Arguments.of(LoanStatus.PENDING, LoanStatus.DISBURSED),
                Arguments.of(LoanStatus.PENDING, LoanStatus.PENDING),
                // REJECTED is terminal
                Arguments.of(LoanStatus.REJECTED, LoanStatus.APPROVED),
                Arguments.of(LoanStatus.REJECTED, LoanStatus.PENDING),
                Arguments.of(LoanStatus.REJECTED, LoanStatus.DISBURSED),
                Arguments.of(LoanStatus.REJECTED, LoanStatus.REJECTED),
                // DISBURSED is terminal
                Arguments.of(LoanStatus.DISBURSED, LoanStatus.APPROVED),
                Arguments.of(LoanStatus.DISBURSED, LoanStatus.PENDING),
                Arguments.of(LoanStatus.DISBURSED, LoanStatus.REJECTED),
                Arguments.of(LoanStatus.DISBURSED, LoanStatus.DISBURSED),
                // APPROVED cannot go back to PENDING or stay APPROVED
                Arguments.of(LoanStatus.APPROVED, LoanStatus.PENDING),
                Arguments.of(LoanStatus.APPROVED, LoanStatus.APPROVED)
        );
    }

    @ParameterizedTest(name = "{0} cannot transition to {1}")
    @MethodSource("illegalTransitions")
    @DisplayName("Illegal transition matrix")
    void illegalTransition_returnsFalse(LoanStatus from, LoanStatus to) {
        assertThat(from.canTransitionTo(to)).isFalse();
    }

    // ── Terminal States ──────────────────────────────────────────────────────

    @Test
    @DisplayName("REJECTED is a terminal state")
    void rejected_isTerminal() {
        assertThat(LoanStatus.REJECTED.isTerminal()).isTrue();
    }

    @Test
    @DisplayName("DISBURSED is a terminal state")
    void disbursed_isTerminal() {
        assertThat(LoanStatus.DISBURSED.isTerminal()).isTrue();
    }

    @Test
    @DisplayName("PENDING is NOT a terminal state")
    void pending_isNotTerminal() {
        assertThat(LoanStatus.PENDING.isTerminal()).isFalse();
    }

    @Test
    @DisplayName("APPROVED is NOT a terminal state")
    void approved_isNotTerminal() {
        assertThat(LoanStatus.APPROVED.isTerminal()).isFalse();
    }
}
