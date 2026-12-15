# RetailPro Electricals — Phase 1 Database Architecture (`DATABASE_ARCHITECTURE.md`)

**Audit Date:** 2026-12-10  
**Primary Database Engine:** MySQL 8.x / MariaDB 10.4+ (`InnoDB`, `utf8mb4_unicode_ci`)  
**Local Offline Database:** Android Room 2.6.1 / SQLite (`retailpro_cache.db`, schema v5)

---

## 1. Cloud Relational Schema (`database/schema.sql` — 22 Tables, 2 Views)

### Core Multi-Tenant, Auth & Audit
1. **`shops`**: Tenant root (`id`, `name`, `tagline`, `owner_name`, `phone`, `email`, `address`, `gstin`, `is_active`).
2. **`roles`**: Normalized roles (`admin`, `staff`).
3. **`users`**: Scoped via `shop_id` FK -> `shops(id)`, `role_id` FK -> `roles(id)`, `username` (UNIQUE), `email` (UNIQUE), `password_hash`, `permissions`, `token_version`, `is_active`.
4. **`user_roles`**: Normalized M2M join (`user_id`, `role_id`, unique `(user_id, role_id)`).
5. **`revoked_tokens`**: JWT `jti` blacklist (`jti` UNIQUE, `token_type`, `user_id`, `expires_at`).
6. **`shop_settings`**: 1-per-shop (`shop_id` UNIQUE FK) business profile, GST default, invoice prefix, currency, UPI ID, `payment_qr_url`, **`logo_base64` (`LONGTEXT`)**, thermal printer config.
7. **`audit_logs`**: Activity log scoped by `shop_id`, `user_id`, `action`, `entity_type`, `entity_id`, `details`, `ip_address`.

### Catalog, Inventory & Media
8. **`categories`**: Scoped via `shop_id`, unique `(shop_id, name)`.
9. **`suppliers`**: Scoped via `shop_id`, `outstanding_balance`, `client_request_id`.
10. **`products`**: Scoped via `shop_id`, unique `(shop_id, sku)` and `(shop_id, barcode)`, electrical specs (`brand`, `model_number`, `product_type`, `voltage`, `wattage`, `warranty_months`, `serial_number`), pricing/GST, `quantity`, `low_stock_threshold`, `image_url`, `client_request_id`, `CHECK` constraints on `quantity >= 0` & prices `>= 0`.
11. **`purchases`** & **`purchase_items`**: Stock-in supplier receipts scoped by `shop_id`.
12. **`inventory_transactions`**: Immutable stock ledger (`SALE`, `PURCHASE`, `ADJUSTMENT`, `RETURN`), `previous_stock`, `new_stock`, `reason`.
13. **`stored_images`**: Currently stores `LONGBLOB` image binaries directly in MySQL (`shop_id`, `image_key`, `mime_type`, `data LONGBLOB`).

### Sales, Customers & Electrical Operations
14. **`customers`**: Scoped via `shop_id`, unique `(shop_id, phone)`, `total_purchases`, `outstanding_balance`, `loyalty_points`, `visit_count`, `client_request_id`.
15. **`bills`** & **`bill_items`**: POS checkout invoices scoped by `shop_id`, unique `(shop_id, invoice_number)`, `client_request_id`, snapshots of name/barcode/purchase_price, GST & discount breakdowns. Exposed via views **`sales`** and **`sale_items`**.
16. **`payments`**: Payment split ledger (`CASH`, `UPI`, `ONLINE`, `CREDIT`, etc.) linked to `bills(id)`.
17. **`warranties`**: Auto-registered or manual warranty periods (`bill_id`, `product_id`, `customer_id`, `serial_number`, `warranty_months`, `expiry_date`, `status`).
18. **`expenses`**: Shop operational expense ledger scoped by `shop_id`.
19. **`sales_returns`** & **`sale_return_items`**: Customer `REFUND`/`REPLACEMENT`/`EXCHANGE` linked to `bills(id)`.

---

## 2. Schema, Storage & Connection Issues Identified

1. **Large Binary Storage in MySQL (Must Move to Object Storage)**:
   - `stored_images.data` uses `LONGBLOB` inside SQL (`schema.sql:455`) and `shop_settings.logo_base64` uses `LONGTEXT` (`schema.sql:335`). Moving media assets (product photos, shop QR codes, shop logos, documents/invoice attachments) to dedicated object storage (S3/R2-compatible or external object bucket/service with metadata/keys in SQL) prevents database bloat and improves backup speed.
2. **Global `UNIQUE` on `client_request_id` Breaks Multi-Shop Isolation**:
   - `suppliers.client_request_id`, `products.client_request_id`, `customers.client_request_id`, and `bills.client_request_id` all declare global `UNIQUE`. Should be composite `UNIQUE (shop_id, client_request_id)`.
3. **Migration Dialect & Drift Issues**:
   - `database/migrations/002_auth_sync_upgrade.sql` uses MariaDB-only `ADD COLUMN IF NOT EXISTS` (fails on MySQL 8.0) and omits `bills.client_request_id` (`app/__init__.py` also omits `bills.client_request_id` in `_migrate_existing_columns()`).
   - `stored_images` in `schema.sql:450-459` omits `fk_stored_images_shop` and `idx_stored_images_shop` defined in `models.py:737`.
   - `database/reset_electrical.sql` is stale (references `retailpro_db` partial subset of 11 tables).
4. **Missing Composite Performance Indexes**:
   - High-traffic queries filter/sort by `(shop_id, is_active, name)` on `products`, `(shop_id, billed_at)` on `bills`, `(shop_id, created_at)` on `inventory_transactions` and `audit_logs`, `(shop_id, status, expiry_date)` on `warranties`, `(shop_id, expense_date)` on `expenses`, `(shop_id, returned_at)` on `sales_returns`, and `(client_request_id)` per shop.
5. **SQLAlchemy Connection Pooling & SSL**:
   - `backend/app/config.py:22-34` relies on default `pool_size=5`, `max_overflow=10` without explicit configurable pool tuning (`DB_POOL_SIZE`, `DB_MAX_OVERFLOW`, `DB_POOL_TIMEOUT`), and `ssl_mode="REQUIRED"` in `PyMySQL` silently skips certificate validation.

---

## 3. Android Room Local Schema (`AppDatabase` v5, `retailpro_cache.db`)

| Entity | Table | Purpose | Sync / Integrity Notes |
|---|---|---|---|
| `ProductEntity` | `cached_products` | Offline catalog search, barcode lookup, stock cache | Stores `updatedAt`; local `quantity` decremented immediately during offline billing |
| `CustomerEntity` | `cached_customers` | Offline customer selection & balance display | Stores `updatedAt`; currently `RetailRepository.updateCustomer` passes `null` for `expectedUpdatedAt` |
| `SupplierEntity` | `cached_suppliers` | Offline supplier list cache | Stores `updatedAt`; `RetailRepository.updateSupplier` passes `null` for `expectedUpdatedAt` |
| `ShopSettingsEntity` | `cached_shop_settings` | Shop header/invoice/GST defaults offline (`id=1`) | Needs shop/session clear on explicit logout |
| `PendingBillEntity` | `pending_bills` | Queued offline bills (`PENDING`/`SYNCING`/`FAILED`, `clientRequestId`) | Protected against silent loss: `.fallbackToDestructiveMigration()` in `AppDatabase.java:38` must be removed/replaced |
| `PendingSyncEntity` | `pending_sync_queue` | Queued Product/Customer/Supplier `CREATE`/`UPDATE` mutations | Supports `clientRequestId`, `expectedUpdatedAt`, `retryCount`, `lastError` |
