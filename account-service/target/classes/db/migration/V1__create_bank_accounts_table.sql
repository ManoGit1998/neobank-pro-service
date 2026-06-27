-- V1__create_bank_accounts_table.sql
-- NeoBank Account Service: Bank accounts table with optimistic locking via `version`

CREATE TABLE IF NOT EXISTS bank_accounts
(
    id              BIGINT         NOT NULL AUTO_INCREMENT,
    account_number  VARCHAR(20)    NOT NULL,
    user_uuid       VARCHAR(36)    NOT NULL,
    account_type    ENUM ('SAVINGS', 'CURRENT', 'SALARY') NOT NULL,
    balance         DECIMAL(15, 2) NOT NULL DEFAULT 0.00,
    currency        VARCHAR(3)     NOT NULL DEFAULT 'INR',
    status          ENUM ('ACTIVE', 'FROZEN', 'CLOSED')   NOT NULL DEFAULT 'ACTIVE',
    version         BIGINT         NOT NULL DEFAULT 0,
    created_at      TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    PRIMARY KEY (id),
    UNIQUE KEY uk_bank_accounts_account_number (account_number),
    INDEX idx_bank_accounts_user_uuid (user_uuid),
    INDEX idx_bank_accounts_status (status),

    CONSTRAINT chk_balance_non_negative CHECK (balance >= 0)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;
