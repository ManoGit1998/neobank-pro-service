package com.neobank.loan.client.dto;

import lombok.Data;

import java.math.BigDecimal;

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
