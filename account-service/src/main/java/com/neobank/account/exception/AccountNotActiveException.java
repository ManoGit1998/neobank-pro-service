package com.neobank.account.exception;

import com.neobank.account.entity.AccountStatus;

public class AccountNotActiveException extends AccountException {
    public AccountNotActiveException(String accountNumber, AccountStatus currentStatus) {
        super("Account " + accountNumber + " is not active (current status: " + currentStatus + ")");
    }
}
