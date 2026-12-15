-- RetailPro Electricals - Smart Shop Management & Barcode Billing System
-- MySQL / MariaDB Database Schema (23 tables + 2 compatibility views)

CREATE DATABASE IF NOT EXISTS retailpro_db
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE retailpro_db;

-- 1. shops (multi-shop tenant isolation)
CREATE TABLE IF NOT EXISTS shops (
    id INT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    tagline VARCHAR(200) NULL,
    owner_name VARCHAR(120) NULL,
    phone VARCHAR(30) NULL,
    email VARCHAR(150) NULL,
    address TEXT NULL,
    gstin VARCHAR(20) NULL,
    is_active TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_shops_name (name)
) ENGINE=InnoDB;

-- 2. roles
CREATE TABLE IF NOT EXISTS roles (
    id INT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(50) NOT NULL UNIQUE,
    description VARCHAR(255) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB;

-- 3. users
CREATE TABLE IF NOT EXISTS users (
    id INT AUTO_INCREMENT PRIMARY KEY,
    shop_id INT NOT NULL DEFAULT 1,
    role_id INT NOT NULL,
    username VARCHAR(64) NOT NULL UNIQUE,
    full_name VARCHAR(120) NOT NULL,
    email VARCHAR(150) NULL UNIQUE,
    phone VARCHAR(20) NULL,
    password_hash VARCHAR(255) NOT NULL,
    permissions VARCHAR(500) NULL,
    token_version INT NOT NULL DEFAULT 1,
    is_active TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_users_shop FOREIGN KEY (shop_id) REFERENCES shops(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_users_role FOREIGN KEY (role_id) REFERENCES roles(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    INDEX idx_users_shop (shop_id),
    INDEX idx_users_role (role_id),
    INDEX idx_users_active (is_active)
) ENGINE=InnoDB;

-- 4. categories
CREATE TABLE IF NOT EXISTS categories (
    id INT AUTO_INCREMENT PRIMARY KEY,
    shop_id INT NOT NULL DEFAULT 1,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(255) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_categories_shop FOREIGN KEY (shop_id) REFERENCES shops(id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    UNIQUE KEY uq_categories_shop_name (shop_id, name),
    INDEX idx_categories_shop (shop_id)
) ENGINE=InnoDB;

-- 5. suppliers
CREATE TABLE IF NOT EXISTS suppliers (
    id INT AUTO_INCREMENT PRIMARY KEY,
    shop_id INT NOT NULL DEFAULT 1,
    name VARCHAR(150) NOT NULL,
    contact_person VARCHAR(120) NULL,
    phone VARCHAR(20) NOT NULL,
    email VARCHAR(150) NULL,
    address TEXT NULL,
    gstin VARCHAR(20) NULL,
    outstanding_balance DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    client_request_id VARCHAR(64) NULL,
    is_active TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_suppliers_shop FOREIGN KEY (shop_id) REFERENCES shops(id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    UNIQUE KEY uq_suppliers_shop_req (shop_id, client_request_id),
    INDEX idx_suppliers_shop (shop_id),
    INDEX idx_suppliers_name (name),
    INDEX idx_suppliers_phone (phone)
) ENGINE=InnoDB;

-- 6. products (with electrical specifications)
CREATE TABLE IF NOT EXISTS products (
    id INT AUTO_INCREMENT PRIMARY KEY,
    shop_id INT NOT NULL DEFAULT 1,
    sku VARCHAR(50) NOT NULL,
    barcode VARCHAR(64) NOT NULL,
    name VARCHAR(180) NOT NULL,
    brand VARCHAR(100) NULL,
    model_number VARCHAR(100) NULL,
    product_type VARCHAR(100) NULL,
    description TEXT NULL,
    voltage VARCHAR(50) NULL,
    wattage VARCHAR(50) NULL,
    warranty_months INT NOT NULL DEFAULT 0,
    serial_number VARCHAR(120) NULL,
    category_id INT NULL,
    supplier_id INT NULL,
    purchase_price DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    selling_price DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    gst_percent DECIMAL(5, 2) NOT NULL DEFAULT 0.00,
    quantity INT NOT NULL DEFAULT 0,
    low_stock_threshold INT NOT NULL DEFAULT 5,
    unit VARCHAR(30) NOT NULL DEFAULT 'pcs',
    image_url VARCHAR(500) NULL,
    client_request_id VARCHAR(64) NULL,
    is_active TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_products_shop FOREIGN KEY (shop_id) REFERENCES shops(id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_products_category FOREIGN KEY (category_id) REFERENCES categories(id)
        ON UPDATE CASCADE ON DELETE SET NULL,
    CONSTRAINT fk_products_supplier FOREIGN KEY (supplier_id) REFERENCES suppliers(id)
        ON UPDATE CASCADE ON DELETE SET NULL,
    CONSTRAINT chk_products_qty CHECK (quantity >= 0),
    CONSTRAINT chk_products_purchase_price CHECK (purchase_price >= 0),
    CONSTRAINT chk_products_selling_price CHECK (selling_price >= 0),
    UNIQUE KEY uq_products_shop_sku (shop_id, sku),
    UNIQUE KEY uq_products_shop_barcode (shop_id, barcode),
    UNIQUE KEY uq_products_shop_req (shop_id, client_request_id),
    INDEX idx_products_shop (shop_id),
    INDEX idx_products_shop_active_name (shop_id, is_active, name),
    INDEX idx_products_name (name),
    INDEX idx_products_brand (brand),
    INDEX idx_products_barcode (barcode),
    INDEX idx_products_category (category_id),
    INDEX idx_products_supplier (supplier_id),
    INDEX idx_products_active_qty (is_active, quantity)
) ENGINE=InnoDB;

-- 7. customers
CREATE TABLE IF NOT EXISTS customers (
    id INT AUTO_INCREMENT PRIMARY KEY,
    shop_id INT NOT NULL DEFAULT 1,
    name VARCHAR(150) NOT NULL,
    phone VARCHAR(20) NOT NULL,
    email VARCHAR(150) NULL,
    address TEXT NULL,
    total_purchases DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    outstanding_balance DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    loyalty_points INT NOT NULL DEFAULT 0,
    visit_count INT NOT NULL DEFAULT 0,
    client_request_id VARCHAR(64) NULL,
    is_active TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_customers_shop FOREIGN KEY (shop_id) REFERENCES shops(id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    UNIQUE KEY uq_customers_shop_phone (shop_id, phone),
    UNIQUE KEY uq_customers_shop_req (shop_id, client_request_id),
    INDEX idx_customers_shop (shop_id),
    INDEX idx_customers_name (name),
    INDEX idx_customers_phone (phone)
) ENGINE=InnoDB;

-- 8. purchases
CREATE TABLE IF NOT EXISTS purchases (
    id INT AUTO_INCREMENT PRIMARY KEY,
    shop_id INT NOT NULL DEFAULT 1,
    purchase_number VARCHAR(50) NOT NULL,
    supplier_id INT NULL,
    user_id INT NOT NULL,
    total_amount DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    paid_amount DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    payment_status VARCHAR(20) NOT NULL DEFAULT 'PAID',
    notes TEXT NULL,
    purchase_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_purchases_shop FOREIGN KEY (shop_id) REFERENCES shops(id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_purchases_supplier FOREIGN KEY (supplier_id) REFERENCES suppliers(id)
        ON UPDATE CASCADE ON DELETE SET NULL,
    CONSTRAINT fk_purchases_user FOREIGN KEY (user_id) REFERENCES users(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    UNIQUE KEY uq_purchases_shop_num (shop_id, purchase_number),
    INDEX idx_purchases_shop (shop_id),
    INDEX idx_purchases_supplier (supplier_id),
    INDEX idx_purchases_date (purchase_date)
) ENGINE=InnoDB;

-- 9. purchase_items
CREATE TABLE IF NOT EXISTS purchase_items (
    id INT AUTO_INCREMENT PRIMARY KEY,
    purchase_id INT NOT NULL,
    product_id INT NOT NULL,
    quantity INT NOT NULL,
    unit_cost DECIMAL(12, 2) NOT NULL,
    total_cost DECIMAL(14, 2) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_purchase_items_purchase FOREIGN KEY (purchase_id) REFERENCES purchases(id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_purchase_items_product FOREIGN KEY (product_id) REFERENCES products(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT chk_purchase_items_qty CHECK (quantity > 0),
    INDEX idx_purchase_items_purchase (purchase_id),
    INDEX idx_purchase_items_product (product_id)
) ENGINE=InnoDB;

-- 10. bills
CREATE TABLE IF NOT EXISTS bills (
    id INT AUTO_INCREMENT PRIMARY KEY,
    shop_id INT NOT NULL DEFAULT 1,
    invoice_number VARCHAR(50) NOT NULL,
    client_request_id VARCHAR(64) NULL,
    customer_id INT NULL,
    user_id INT NOT NULL,
    subtotal DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    discount_percent DECIMAL(5, 2) NOT NULL DEFAULT 0.00,
    discount_amount DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    gst_amount DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    total_amount DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    paid_amount DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    outstanding_amount DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    loyalty_points_earned INT NOT NULL DEFAULT 0,
    payment_status VARCHAR(20) NOT NULL DEFAULT 'PAID',
    notes TEXT NULL,
    billed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_bills_shop FOREIGN KEY (shop_id) REFERENCES shops(id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_bills_customer FOREIGN KEY (customer_id) REFERENCES customers(id)
        ON UPDATE CASCADE ON DELETE SET NULL,
    CONSTRAINT fk_bills_user FOREIGN KEY (user_id) REFERENCES users(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    UNIQUE KEY uq_bills_shop_invoice (shop_id, invoice_number),
    UNIQUE KEY uq_bills_shop_req (shop_id, client_request_id),
    INDEX idx_bills_shop (shop_id),
    INDEX idx_bills_shop_billed_at (shop_id, billed_at),
    INDEX idx_bills_invoice (invoice_number),
    INDEX idx_bills_customer (customer_id),
    INDEX idx_bills_user (user_id),
    INDEX idx_bills_billed_at (billed_at)
) ENGINE=InnoDB;

-- 11. bill_items
CREATE TABLE IF NOT EXISTS bill_items (
    id INT AUTO_INCREMENT PRIMARY KEY,
    bill_id INT NOT NULL,
    product_id INT NOT NULL,
    product_name_snapshot VARCHAR(180) NOT NULL,
    barcode_snapshot VARCHAR(64) NOT NULL,
    serial_number VARCHAR(120) NULL,
    warranty_months INT NOT NULL DEFAULT 0,
    quantity INT NOT NULL,
    unit_price DECIMAL(12, 2) NOT NULL,
    purchase_price_snapshot DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    gst_percent DECIMAL(5, 2) NOT NULL DEFAULT 0.00,
    gst_amount DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    discount_amount DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    line_total DECIMAL(14, 2) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_bill_items_bill FOREIGN KEY (bill_id) REFERENCES bills(id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_bill_items_product FOREIGN KEY (product_id) REFERENCES products(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT chk_bill_items_qty CHECK (quantity > 0),
    INDEX idx_bill_items_bill (bill_id),
    INDEX idx_bill_items_product (product_id)
) ENGINE=InnoDB;

-- 12. payments
CREATE TABLE IF NOT EXISTS payments (
    id INT AUTO_INCREMENT PRIMARY KEY,
    bill_id INT NOT NULL,
    payment_method VARCHAR(30) NOT NULL,
    amount DECIMAL(14, 2) NOT NULL,
    reference_number VARCHAR(100) NULL,
    paid_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_payments_bill FOREIGN KEY (bill_id) REFERENCES bills(id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    INDEX idx_payments_bill (bill_id),
    INDEX idx_payments_method (payment_method),
    INDEX idx_payments_paid_at (paid_at)
) ENGINE=InnoDB;

-- 13. inventory_transactions
CREATE TABLE IF NOT EXISTS inventory_transactions (
    id INT AUTO_INCREMENT PRIMARY KEY,
    shop_id INT NOT NULL DEFAULT 1,
    product_id INT NOT NULL,
    user_id INT NOT NULL,
    transaction_type VARCHAR(30) NOT NULL,
    quantity_change INT NOT NULL,
    previous_stock INT NOT NULL,
    new_stock INT NOT NULL,
    reference_type VARCHAR(30) NULL,
    reference_id INT NULL,
    reason VARCHAR(255) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_inv_tx_shop FOREIGN KEY (shop_id) REFERENCES shops(id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_inv_tx_product FOREIGN KEY (product_id) REFERENCES products(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_inv_tx_user FOREIGN KEY (user_id) REFERENCES users(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    INDEX idx_inv_tx_shop (shop_id),
    INDEX idx_inv_tx_product (product_id),
    INDEX idx_inv_tx_type (transaction_type),
    INDEX idx_inv_tx_created (created_at)
) ENGINE=InnoDB;

-- 14. shop_settings
CREATE TABLE IF NOT EXISTS shop_settings (
    id INT AUTO_INCREMENT PRIMARY KEY,
    shop_id INT NOT NULL DEFAULT 1 UNIQUE,
    shop_name VARCHAR(150) NOT NULL DEFAULT 'RetailPro Electricals',
    tagline VARCHAR(200) NULL DEFAULT 'Switches, Wiring, Lighting & Electrical Supplies',
    address TEXT NULL,
    phone VARCHAR(30) NULL,
    email VARCHAR(150) NULL,
    gstin VARCHAR(20) NULL,
    default_gst_percent DECIMAL(5, 2) NOT NULL DEFAULT 18.00,
    invoice_prefix VARCHAR(20) NOT NULL DEFAULT 'ELE',
    currency_symbol VARCHAR(10) NOT NULL DEFAULT '₹',
    currency_code VARCHAR(10) NOT NULL DEFAULT 'INR',
    receipt_footer VARCHAR(255) NULL DEFAULT 'Thank you for shopping at RetailPro Electricals!',
    upi_id VARCHAR(120) NULL,
    payment_qr_url VARCHAR(500) NULL,
    logo_url VARCHAR(500) NULL,
    logo_base64 LONGTEXT NULL,
    printer_width_mm INT NOT NULL DEFAULT 58,
    printer_name VARCHAR(120) NULL,
    low_stock_alerts_enabled TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_shop_settings_shop FOREIGN KEY (shop_id) REFERENCES shops(id)
        ON UPDATE CASCADE ON DELETE CASCADE
) ENGINE=InnoDB;

-- 15. audit_logs
CREATE TABLE IF NOT EXISTS audit_logs (
    id INT AUTO_INCREMENT PRIMARY KEY,
    shop_id INT NOT NULL DEFAULT 1,
    user_id INT NULL,
    action VARCHAR(100) NOT NULL,
    entity_type VARCHAR(50) NOT NULL,
    entity_id INT NULL,
    details TEXT NULL,
    ip_address VARCHAR(64) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_audit_shop FOREIGN KEY (shop_id) REFERENCES shops(id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_audit_user FOREIGN KEY (user_id) REFERENCES users(id)
        ON UPDATE CASCADE ON DELETE SET NULL,
    INDEX idx_audit_shop (shop_id),
    INDEX idx_audit_user (user_id),
    INDEX idx_audit_entity (entity_type, entity_id),
    INDEX idx_audit_created (created_at)
) ENGINE=InnoDB;

-- 16. warranties (electrical serial & warranty expiry tracking)
CREATE TABLE IF NOT EXISTS warranties (
    id INT AUTO_INCREMENT PRIMARY KEY,
    shop_id INT NOT NULL DEFAULT 1,
    bill_id INT NULL,
    product_id INT NOT NULL,
    customer_id INT NULL,
    product_name VARCHAR(180) NOT NULL,
    serial_number VARCHAR(120) NULL,
    warranty_months INT NOT NULL DEFAULT 12,
    purchase_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expiry_date DATETIME NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    notes TEXT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_warranties_shop FOREIGN KEY (shop_id) REFERENCES shops(id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_warranties_bill FOREIGN KEY (bill_id) REFERENCES bills(id)
        ON UPDATE CASCADE ON DELETE SET NULL,
    CONSTRAINT fk_warranties_product FOREIGN KEY (product_id) REFERENCES products(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_warranties_customer FOREIGN KEY (customer_id) REFERENCES customers(id)
        ON UPDATE CASCADE ON DELETE SET NULL,
    INDEX idx_warranties_shop (shop_id),
    INDEX idx_warranties_expiry (expiry_date),
    INDEX idx_warranties_serial (serial_number)
) ENGINE=InnoDB;

-- 17. expenses
CREATE TABLE IF NOT EXISTS expenses (
    id INT AUTO_INCREMENT PRIMARY KEY,
    shop_id INT NOT NULL DEFAULT 1,
    user_id INT NOT NULL,
    category VARCHAR(80) NOT NULL,
    title VARCHAR(180) NOT NULL,
    amount DECIMAL(14, 2) NOT NULL,
    payment_method VARCHAR(30) NOT NULL DEFAULT 'CASH',
    expense_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    notes TEXT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_expenses_shop FOREIGN KEY (shop_id) REFERENCES shops(id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_expenses_user FOREIGN KEY (user_id) REFERENCES users(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    INDEX idx_expenses_shop (shop_id),
    INDEX idx_expenses_date (expense_date)
) ENGINE=InnoDB;

-- 18. sales_returns (returns, replacements & exchanges)
CREATE TABLE IF NOT EXISTS sales_returns (
    id INT AUTO_INCREMENT PRIMARY KEY,
    shop_id INT NOT NULL DEFAULT 1,
    return_number VARCHAR(50) NOT NULL,
    bill_id INT NOT NULL,
    customer_id INT NULL,
    product_id INT NOT NULL,
    user_id INT NOT NULL,
    quantity INT NOT NULL,
    refund_amount DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    return_type VARCHAR(30) NOT NULL DEFAULT 'REFUND',
    reason VARCHAR(255) NOT NULL,
    returned_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_returns_shop FOREIGN KEY (shop_id) REFERENCES shops(id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_returns_bill FOREIGN KEY (bill_id) REFERENCES bills(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_returns_customer FOREIGN KEY (customer_id) REFERENCES customers(id)
        ON UPDATE CASCADE ON DELETE SET NULL,
    CONSTRAINT fk_returns_product FOREIGN KEY (product_id) REFERENCES products(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_returns_user FOREIGN KEY (user_id) REFERENCES users(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    UNIQUE KEY uq_returns_shop_num (shop_id, return_number),
    INDEX idx_returns_shop (shop_id),
    INDEX idx_returns_bill (bill_id),
    INDEX idx_returns_date (returned_at)
) ENGINE=InnoDB;

-- 19. stored_images (legacy read-only fallback for pre-object-storage upgrades)
CREATE TABLE IF NOT EXISTS stored_images (
    id INT AUTO_INCREMENT PRIMARY KEY,
    shop_id INT NOT NULL DEFAULT 1,
    image_key VARCHAR(120) NOT NULL UNIQUE,
    mime_type VARCHAR(64) NOT NULL DEFAULT 'image/jpeg',
    data LONGBLOB NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_stored_images_shop FOREIGN KEY (shop_id) REFERENCES shops(id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    INDEX idx_stored_images_shop (shop_id),
    INDEX idx_stored_images_key (image_key)
) ENGINE=InnoDB;

-- 23. media_assets (object storage asset registry - product photos, logos, QR codes, documents)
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

-- 20. user_roles (normalized M2M mapping between users and roles)
CREATE TABLE IF NOT EXISTS user_roles (
    id INT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NOT NULL,
    role_id INT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users(id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_user_roles_role FOREIGN KEY (role_id) REFERENCES roles(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    UNIQUE KEY uq_user_role_pair (user_id, role_id)
) ENGINE=InnoDB;

-- 21. sale_return_items (line-level audit for customer returns & exchanges)
CREATE TABLE IF NOT EXISTS sale_return_items (
    id INT AUTO_INCREMENT PRIMARY KEY,
    sales_return_id INT NOT NULL,
    product_id INT NOT NULL,
    quantity INT NOT NULL,
    refund_amount DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_ret_items_ret FOREIGN KEY (sales_return_id) REFERENCES sales_returns(id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_ret_items_prod FOREIGN KEY (product_id) REFERENCES products(id)
        ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB;

-- 22. revoked_tokens (JWT access & refresh token revocation list)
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

-- Compatibility views exposing `bills`/`bill_items` as `sales`/`sale_items`
CREATE OR REPLACE VIEW sales AS SELECT * FROM bills;
CREATE OR REPLACE VIEW sale_items AS SELECT * FROM bill_items;
