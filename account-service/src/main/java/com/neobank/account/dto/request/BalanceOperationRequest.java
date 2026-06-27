package com.neobank.account.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

/**
 * Used by internal balance-mutating endpoints (debit/credit) — these are the
 * endpoints Transaction Service will call via Feign during a fund transfer.
 * Kept separate from CreateAccountRequest since the validation rules differ
 * (amount must be positive here; not relevant on account creation).
 */
@Data
public class BalanceOperationRequest {

    @NotNull(message = "Amount is required")
    @DecimalMin(value = "0.01", message = "Amount must be greater than zero")
    private BigDecimal amount;

    @NotBlank(message = "Reference is required for traceability")
    private String reference;   // e.g. transaction_ref from Transaction Service, for audit/idempotency correlation
}
