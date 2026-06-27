package com.neobank.loan.entity;

import java.util.EnumSet;
import java.util.Set;

/**
 * The state machine for a loan application lives HERE, not scattered across
 * if/else checks in the service layer. Each status knows which statuses it's
 * legally allowed to transition TO. This means "can PENDING become DISBURSED
 * directly?" has exactly one place to look (no — see PENDING.allowedNext)
 * and exactly one place to change if the business rules ever evolve.
 *
 * Legal transitions:
 *   PENDING    -> APPROVED, REJECTED
 *   APPROVED   -> DISBURSED, REJECTED   (an approved-but-not-yet-disbursed loan can still be rejected, e.g. compliance hold)
 *   REJECTED   -> (terminal — no transitions out)
 *   DISBURSED  -> (terminal — no transitions out)
 */
public enum LoanStatus {

    PENDING {
        @Override
        public Set<LoanStatus> allowedNext() {
            return EnumSet.of(APPROVED, REJECTED);
        }
    },
    APPROVED {
        @Override
        public Set<LoanStatus> allowedNext() {
            return EnumSet.of(DISBURSED, REJECTED);
        }
    },
    REJECTED {
        @Override
        public Set<LoanStatus> allowedNext() {
            return EnumSet.noneOf(LoanStatus.class);
        }
    },
    DISBURSED {
        @Override
        public Set<LoanStatus> allowedNext() {
            return EnumSet.noneOf(LoanStatus.class);
        }
    };

    public abstract Set<LoanStatus> allowedNext();

    public boolean canTransitionTo(LoanStatus target) {
        return allowedNext().contains(target);
    }

    public boolean isTerminal() {
        return allowedNext().isEmpty();
    }
}
