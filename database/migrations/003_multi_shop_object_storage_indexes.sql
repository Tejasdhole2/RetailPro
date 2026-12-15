-- Migration 003: Multi-Shop Composite Idempotency Keys, Object Storage Registry & Performance Indexes
-- Compatible with MySQL 8.0+ and MariaDB 10.4+

USE retailpro_db;

CREATE TABLE IF NOT EXISTS media_assets (
    id INT AUTO_INCREMENT PRIMARY KEY,
    shop_id INT NOT NULL DEFAULT 1,
    asset_type VARCHAR(40) NOT NULL,
    file_key VARCHAR(120) NOT NULL,
    object_key VARCHAR(255) NOT NULL UNIQUE,
    mime_type VARCHAR(64) NOT NULL DEFAULT 'image/jpeg',
    size_bytes INT NOT NULL DEFAULT 0,
    storage_provider VARCHAR(30) NOT NULL DEFAULT 'filesystem',
    checksum_sha256 VARCHAR(64) NULL,
    public_url VARCHAR(500) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_media_assets_shop FOREIGN KEY (shop_id) REFERENCES shops(id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    UNIQUE KEY uq_media_shop_file_key (shop_id, file_key),
    INDEX idx_media_shop_type (shop_id, asset_type)
) ENGINE=InnoDB;

DROP PROCEDURE IF EXISTS sp_retailpro_migrate_003;
DELIMITER $$
CREATE PROCEDURE sp_retailpro_migrate_003()
BEGIN
    DECLARE v_idx VARCHAR(128);

    -- Ensure bills.client_request_id exists
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bills' AND COLUMN_NAME = 'client_request_id'
    ) THEN
        ALTER TABLE bills ADD COLUMN client_request_id VARCHAR(64) NULL;
    END IF;

    -- Ensure shop_settings.logo_url exists
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'shop_settings' AND COLUMN_NAME = 'logo_url'
    ) THEN
        ALTER TABLE shop_settings ADD COLUMN logo_url VARCHAR(500) NULL AFTER payment_qr_url;
    END IF;

    -- Drop legacy single-column UNIQUE indexes on client_request_id (tables: suppliers, products, customers, bills)
    SELECT INDEX_NAME INTO v_idx FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'suppliers' AND COLUMN_NAME = 'client_request_id' AND NON_UNIQUE = 0
    GROUP BY INDEX_NAME HAVING COUNT(*) = 1 LIMIT 1;
    IF v_idx IS NOT NULL THEN
        SET @sql = CONCAT('ALTER TABLE suppliers DROP INDEX `', v_idx, '`');
        PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
    END IF;
    SET v_idx = NULL;

    SELECT INDEX_NAME INTO v_idx FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'products' AND COLUMN_NAME = 'client_request_id' AND NON_UNIQUE = 0
    GROUP BY INDEX_NAME HAVING COUNT(*) = 1 LIMIT 1;
    IF v_idx IS NOT NULL THEN
        SET @sql = CONCAT('ALTER TABLE products DROP INDEX `', v_idx, '`');
        PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
    END IF;
    SET v_idx = NULL;

    SELECT INDEX_NAME INTO v_idx FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'customers' AND COLUMN_NAME = 'client_request_id' AND NON_UNIQUE = 0
    GROUP BY INDEX_NAME HAVING COUNT(*) = 1 LIMIT 1;
    IF v_idx IS NOT NULL THEN
        SET @sql = CONCAT('ALTER TABLE customers DROP INDEX `', v_idx, '`');
        PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
    END IF;
    SET v_idx = NULL;

    SELECT INDEX_NAME INTO v_idx FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bills' AND COLUMN_NAME = 'client_request_id' AND NON_UNIQUE = 0
    GROUP BY INDEX_NAME HAVING COUNT(*) = 1 LIMIT 1;
    IF v_idx IS NOT NULL THEN
        SET @sql = CONCAT('ALTER TABLE bills DROP INDEX `', v_idx, '`');
        PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
    END IF;

    -- Add composite per-shop idempotency unique keys
    IF NOT EXISTS (SELECT 1 FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'suppliers' AND INDEX_NAME = 'uq_suppliers_shop_req') THEN
        ALTER TABLE suppliers ADD UNIQUE KEY uq_suppliers_shop_req (shop_id, client_request_id);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'products' AND INDEX_NAME = 'uq_products_shop_req') THEN
        ALTER TABLE products ADD UNIQUE KEY uq_products_shop_req (shop_id, client_request_id);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'customers' AND INDEX_NAME = 'uq_customers_shop_req') THEN
        ALTER TABLE customers ADD UNIQUE KEY uq_customers_shop_req (shop_id, client_request_id);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bills' AND INDEX_NAME = 'uq_bills_shop_req') THEN
        ALTER TABLE bills ADD UNIQUE KEY uq_bills_shop_req (shop_id, client_request_id);
    END IF;

    -- Performance composite indexes
    IF NOT EXISTS (SELECT 1 FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'products' AND INDEX_NAME = 'idx_products_shop_active_name') THEN
        ALTER TABLE products ADD INDEX idx_products_shop_active_name (shop_id, is_active, name);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bills' AND INDEX_NAME = 'idx_bills_shop_billed_at') THEN
        ALTER TABLE bills ADD INDEX idx_bills_shop_billed_at (shop_id, billed_at);
    END IF;
END$$
DELIMITER ;

CALL sp_retailpro_migrate_003();
DROP PROCEDURE IF EXISTS sp_retailpro_migrate_003;
