package com.neobank.loan.exception;

public class UnauthorizedLoanAccessException extends LoanException {
    public UnauthorizedLoanAccessException() {
        super("You do not have permission to access this loan application");
    }
}
