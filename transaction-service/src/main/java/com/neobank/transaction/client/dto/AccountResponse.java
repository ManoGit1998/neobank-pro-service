package com.neobank.transaction.client.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * Mirrors Account Service's AccountResponse — only the fields Transaction
 * Service actually needs. Deliberately NOT a shared library between services;
 * each service owns its own contract view, even if it means light duplication.
 */
@Data
public class AccountResponse {
    private Long id;
    private String accountNumber;
    private String userUuid;
    private String accountType;
    private BigDecimal balance;
    private String currency;
    private String status;
}
