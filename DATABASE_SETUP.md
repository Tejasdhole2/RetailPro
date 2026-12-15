# RetailPro Electricals – Database Setup & Schema Guide

## 1. Overview

RetailPro uses a normalized **19-table** MySQL/MariaDB relational database (`retailpro_db`) using `InnoDB` for ACID transactions, row-level locking (`SELECT ... FOR UPDATE`), `shop_id` multi-shop tenant isolation, foreign-key referential integrity, and `utf8mb4` Unicode support (`₹`, Hindi, Marathi).

## 2. Tables

| # | Table | Purpose |
|---|-------|---------|
| 1 | `shops` | Multi-shop tenant registry |
| 2 | `roles` | Role definitions (`admin`, `staff`) |
| 3 | `users` | Staff and admin accounts with Werkzeug password hashes & permissions |
| 4 | `categories` | Electrical categories scoped per `shop_id` |
| 5 | `suppliers` | Supplier contacts, GSTIN, and `outstanding_balance` |
| 6 | `products` | Products with brand, model, voltage, wattage, warranty months, serial, unique per-shop SKU & barcode |
| 7 | `customers` | Customers with `total_purchases`, `outstanding_balance`, and `loyalty_points` |
| 8 | `purchases` | Stock-in purchase orders with paid/credit status |
| 9 | `purchase_items` | Line items per purchase order |
| 10 | `bills` | Invoices with subtotal, discount, GST, `paid_amount`, `outstanding_amount`, `loyalty_points_earned`, `client_request_id` |
| 11 | `bill_items` | Immutable product, cost, serial number & warranty snapshots per line |
| 12 | `payments` | Payment records (`CASH`, `ONLINE`, `UPI`, `CARD`, `OTHER`) |
| 13 | `inventory_transactions` | Stock ledger (`STOCK_IN`, `SALE`, `RETURN`, `REPLACEMENT`, `ADJUSTMENT_ADD`, `ADJUSTMENT_SUB`) |
| 14 | `shop_settings` | Shop profile, GSTIN, UPI QR URL, printer width (`58`/`80`mm) & printer name |
| 15 | `audit_logs` | Security and operational activity history |
| 16 | `warranties` | Serial & warranty expiry records (`ACTIVE`, `CLAIMED`, `REPLACED`, `EXPIRED`) |
| 17 | `expenses` | Shop operational expenses |
| 18 | `sales_returns` | Customer refunds, exchanges & warranty replacements |
| 19 | `stored_images` | Cloud-persistent `LONGBLOB` storage for product photos & UPI QR codes |

## 3. Initialization & Cloud Migration

- `database/schema.sql`: Creates `retailpro_db` and all 19 tables, foreign keys, composite per-shop unique keys, check constraints, and indexes.
- `database/reset_electrical.sql`: Clean electrical shop reset script.
- Auto-init & column migration (`AUTO_INIT_DB=true`): `backend/app/__init__.py` creates missing tables and runs safe `ALTER TABLE ... ADD COLUMN` upgrades on existing databases automatically.
