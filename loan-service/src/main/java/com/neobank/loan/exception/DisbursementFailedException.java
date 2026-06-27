package com.neobank.loan.exception;

/**
 * Thrown when the Feign call to credit the disbursement account fails. The
 * loan application's status is intentionally NOT changed to DISBURSED in
 * this case — it remains APPROVED, so disbursement can be safely retried
 * later without re-running the approval workflow.
 */
public class DisbursementFailedException extends LoanException {
    public DisbursementFailedException(String applicationRef, String reason) {
        super("Disbursement failed for application " + applicationRef + ": " + reason);
    }
}
