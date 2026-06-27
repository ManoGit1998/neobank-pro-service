-- V1__create_transactions_table.sql
-- NeoBank Transaction Service: transactions table.
-- transaction_ref is the idempotency key — UNIQUE constraint is what actually
-- enforces "this exact request has already been processed" at the DB level,
-- not just at the application layer.

CREATE TABLE IF NOT EXISTS transactions
(
    id               BIGINT         NOT NULL AUTO_INCREMENT,
    transaction_ref  VARCHAR(36)    NOT NULL,
    from_account     VARCHAR(20)    NULL,
    to_account       VARCHAR(20)    NULL,
    amount           DECIMAL(15, 2) NOT NULL,
    currency         VARCHAR(3)     NOT NULL DEFAULT 'INR',
    type             ENUM ('TRANSFER', 'DEPOSIT', 'WITHDRAWAL') NOT NULL,
    status           ENUM ('PENDING', 'SUCCESS', 'FAILED', 'REVERSED') NOT NULL DEFAULT 'PENDING',
    failure_reason   VARCHAR(255)   NULL,
    initiated_by     VARCHAR(36)    NOT NULL,
    created_at       TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    PRIMARY KEY (id),
    UNIQUE KEY uk_transactions_ref (transaction_ref),
    INDEX idx_transactions_from_account (from_account),
    INDEX idx_transactions_to_account (to_account),
    INDEX idx_transactions_initiated_by (initiated_by),
    INDEX idx_transactions_status (status),
    INDEX idx_transactions_created_at (created_at),

    CONSTRAINT chk_txn_amount_positive CHECK (amount > 0)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;
