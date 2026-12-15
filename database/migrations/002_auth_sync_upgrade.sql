-- Migration 002: JWT Refresh/Revocation & Offline Sync Idempotency
-- Safe to run on an existing retailpro_db MySQL/MariaDB database.

USE retailpro_db;

ALTER TABLE users
    ADD COLUMN IF NOT EXISTS token_version INT NOT NULL DEFAULT 1;

ALTER TABLE products
    ADD COLUMN IF NOT EXISTS client_request_id VARCHAR(64) NULL UNIQUE;

ALTER TABLE customers
    ADD COLUMN IF NOT EXISTS client_request_id VARCHAR(64) NULL UNIQUE;

ALTER TABLE suppliers
    ADD COLUMN IF NOT EXISTS client_request_id VARCHAR(64) NULL UNIQUE;

CREATE TABLE IF NOT EXISTS revoked_tokens (
    id INT AUTO_INCREMENT PRIMARY KEY,
    jti VARCHAR(64) NOT NULL UNIQUE,
    token_type VARCHAR(20) NOT NULL DEFAULT 'access',
    user_id INT NULL,
    expires_at DATETIME NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_revoked_tokens_user FOREIGN KEY (user_id) REFERENCES users(id)
        ON UPDATE CASCADE ON DELETE SET NULL,
    INDEX idx_revoked_tokens_jti (jti),
    INDEX idx_revoked_tokens_exp (expires_at)
) ENGINE=InnoDB;
