package com.neobank.loan.entity;

import com.neobank.loan.exception.IllegalLoanStateTransitionException;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UuidGenerator;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "loan_applications")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LoanApplication {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @UuidGenerator
    @Column(name = "application_ref", nullable = false, unique = true, updatable = false, length = 36)
    private String applicationRef;

    @Column(name = "applicant_uuid", nullable = false, length = 36)
    private String applicantUuid;

    @Enumerated(EnumType.STRING)
    @Column(name = "loan_type", nullable = false, length = 20)
    private LoanType loanType;

    @Column(name = "principal_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal principalAmount;

    @Column(name = "interest_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal interestRate;

    @Column(name = "tenure_months", nullable = false)
    private Integer tenureMonths;

    @Column(name = "emi_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal emiAmount;

    @Column(name = "disbursement_account", nullable = false, length = 20)
    private String disbursementAccount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private LoanStatus status = LoanStatus.PENDING;

    @Column(name = "rejection_reason", length = 255)
    private String rejectionReason;

    @Column(name = "reviewed_by", length = 36)
    private String reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "disbursed_at")
    private LocalDateTime disbursedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    /**
     * The single gateway through which this entity's status is ever allowed
     * to change. Every approve/reject/disburse operation in the service layer
     * goes through this method instead of calling setStatus() directly — that
     * indirection is what guarantees an illegal transition (e.g. trying to
     * disburse a still-PENDING loan) is caught at the domain level, not just
     * hoped to never happen because the service layer "should" check first.
     */
    public void transitionTo(LoanStatus target) {
        if (!this.status.canTransitionTo(target)) {
            throw new IllegalLoanStateTransitionException(this.applicationRef, this.status, target);
        }
        this.status = target;
    }
}
