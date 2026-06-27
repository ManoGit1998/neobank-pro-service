package com.neobank.loan.dto.response;

import com.neobank.loan.entity.LoanStatus;
import com.neobank.loan.entity.LoanType;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
public class LoanResponse {

    private String applicationRef;
    private String applicantUuid;
    private LoanType loanType;
    private BigDecimal principalAmount;
    private BigDecimal interestRate;
    private Integer tenureMonths;
    private BigDecimal emiAmount;
    private String disbursementAccount;
    private LoanStatus status;
    private String rejectionReason;
    private String reviewedBy;
    private LocalDateTime reviewedAt;
    private LocalDateTime disbursedAt;
    private LocalDateTime createdAt;
}
