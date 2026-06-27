package com.neobank.loan.exception;

import com.neobank.loan.entity.LoanStatus;

/**
 * Thrown by LoanApplication.transitionTo() when an attempted status change
 * isn't legal from the current state — e.g. trying to disburse a PENDING
 * loan, or reject an already-DISBURSED one. This is a 409 Conflict at the
 * HTTP layer: the request is well-formed, but the resource's current state
 * doesn't allow it.
 */
public class IllegalLoanStateTransitionException extends LoanException {
    public IllegalLoanStateTransitionException(String applicationRef, LoanStatus from, LoanStatus to) {
        super(String.format(
                "Cannot transition loan application %s from %s to %s",
                applicationRef, from, to
        ));
    }
}
