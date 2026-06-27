package com.neobank.loan.exception;

public class LoanApplicationNotFoundException extends LoanException {
    public LoanApplicationNotFoundException(String ref) {
        super("Loan application not found: " + ref);
    }
}
