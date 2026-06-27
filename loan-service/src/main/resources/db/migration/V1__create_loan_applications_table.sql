-- V1__create_loan_applications_table.sql
-- NeoBank Loan Service: loan applications table with full lifecycle tracking.

CREATE TABLE IF NOT EXISTS loan_applications
(
    id                  BIGINT         NOT NULL AUTO_INCREMENT,
    application_ref     VARCHAR(36)    NOT NULL,
    applicant_uuid      VARCHAR(36)    NOT NULL,
    loan_type           ENUM ('PERSONAL', 'HOME', 'VEHICLE', 'EDUCATION') NOT NULL,
    principal_amount    DECIMAL(15, 2) NOT NULL,
    interest_rate       DECIMAL(5, 2)  NOT NULL,
    tenure_months       INT            NOT NULL,
    emi_amount          DECIMAL(15, 2) NOT NULL,
    disbursement_account VARCHAR(20)   NOT NULL,
    status              ENUM ('PENDING', 'APPROVED', 'REJECTED', 'DISBURSED') NOT NULL DEFAULT 'PENDING',
    rejection_reason    VARCHAR(255)   NULL,
    reviewed_by         VARCHAR(36)    NULL,
    reviewed_at         TIMESTAMP      NULL,
    disbursed_at        TIMESTAMP      NULL,
    created_at          TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    PRIMARY KEY (id),
    UNIQUE KEY uk_loan_applications_ref (application_ref),
    INDEX idx_loan_applications_applicant (applicant_uuid),
    INDEX idx_loan_applications_status (status),
    INDEX idx_loan_applications_created_at (created_at),

    CONSTRAINT chk_loan_principal_positive CHECK (principal_amount > 0),
    CONSTRAINT chk_loan_tenure_positive CHECK (tenure_months > 0)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;
