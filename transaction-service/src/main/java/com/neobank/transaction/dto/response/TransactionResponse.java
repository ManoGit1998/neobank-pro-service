package com.neobank.transaction.dto.response;

import com.neobank.transaction.entity.TransactionStatus;
import com.neobank.transaction.entity.TransactionType;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
public class TransactionResponse {

    private String transactionRef;
    private String fromAccount;
    private String toAccount;
    private BigDecimal amount;
    private String currency;
    private TransactionType type;
    private TransactionStatus status;
    private String failureReason;
    private LocalDateTime createdAt;
}
