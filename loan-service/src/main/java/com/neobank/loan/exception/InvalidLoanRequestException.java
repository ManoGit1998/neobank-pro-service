package com.neobank.loan.exception;

public class InvalidLoanRequestException extends LoanException {
    public InvalidLoanRequestException(String message) {
        super(message);
    }
}
