# RetailPro Electricals – REST API Documentation

Base URL: `https://<your-cloud-host>/api` (or `http://10.0.2.2:5000/api` in emulator)
All protected endpoints require header: `Authorization: Bearer <jwt_token>`. Data is isolated per `shop_id` from the authenticated user's JWT/account.

## Response Envelope

```json
{
  "success": true,
  "message": "Success",
  "data": {}
}
```

## Endpoints

### Health
- `GET /api/health` — Verifies API and MySQL database connectivity.

### Authentication, Multi-Shop Onboarding & Users
- `GET /api/health` — Verifies API and MySQL database connectivity.
- `GET /api/auth/setup-status` — Checks whether initial shop owner setup is needed.
- `POST /api/auth/setup-admin` — Creates the first shop owner account (blocked with `403` once users exist). Returns `token`, `access_token`, `refresh_token`, `expires_in`, and `user`.
- `POST /api/auth/register-shop` — Registers a separate multi-tenant shop + Admin user. Returns `token`, `access_token`, `refresh_token`, `expires_in`, `user`, and `shop`.
- `POST /api/auth/login` — Body: `{ "username", "password" }`. Returns JWT `access_token`, `refresh_token`, `expires_in`, and `user`.
- `POST /api/auth/refresh` — Body: `{ "refresh_token" }`. Rotates the refresh token (revoking the previous `jti`) and issues a fresh `access_token` + `refresh_token`.
- `POST /api/auth/logout` — Revokes the active access token and optional `refresh_token` (`revoked_tokens`).
- `POST /api/auth/forgot-password` — Verifies `{ "username", "contact", "new_password" }` against registered phone/email or shop contact, resets password, and increments `token_version` to invalidate prior sessions.
- `POST /api/auth/register` *(admin)* — Creates a new `admin` or `staff` account with optional `permissions` inside the current shop.
- `POST /api/auth/change-password` — Body: `{ "current_password", "new_password" }`. Invalidates prior tokens via `token_version`.
- `GET /api/auth/me`, `PUT /api/auth/me` — Fetch or update logged-in user's profile (`full_name`, `phone`, `email`).
- `GET /api/users` *(admin)*, `PUT /api/users/{id}` *(admin)* — Manage shop user accounts & permissions.

### Products & Categories
- `GET /api/categories`, `POST /api/categories` *(admin)*
- `GET /api/products?page=1&per_page=20&search=&category_id=&low_stock=&stock_status=&sort_by=` — Supports electrical spec search (`brand`, `model_number`, `serial_number`), stock filter (`IN_STOCK|LOW_STOCK|OUT_OF_STOCK`), and sorting (`name_asc|price_asc|price_desc|stock_asc|stock_desc`).
- `POST /api/products` *(admin)* — Creates product with electrical specs (`brand`, `model_number`, `product_type`, `voltage`, `wattage`, `warranty_months`, `serial_number`), auto-generates unique EAN-13 barcode per shop if omitted.
- `POST /api/products/upload-image` *(admin)*, `GET /api/products/images/{filename}` — Uploads/serves product photos from MySQL `stored_images`.
- `GET /api/products/{id}`, `PUT /api/products/{id}` *(admin)*, `DELETE /api/products/{id}` *(admin)*, `GET /api/products/barcode/{barcode}`

### Billing, Credit Collection & Invoices
- `POST /api/bills` — Transactional POS checkout supporting full, `PARTIAL`, and `CREDIT` payments, serial capture, auto-creating `warranties` when `warranty_months > 0`, and awarding customer loyalty points.
- `POST /api/bills/{id}/collect-payment` — Collects partial/full payment against an outstanding credit bill.
- `GET /api/bills`, `GET /api/bills/{id}`, `DELETE /api/bills/{id}` *(admin, restores stock)*
- `GET /api/bills/{id}/invoice?format=json|pdf` — Structured invoice JSON or ReportLab PDF.

### Electrical Operations (Warranties, Returns, Expenses)
- `GET /api/warranties?search=&status=ACTIVE|EXPIRING|EXPIRED|CLAIMED|REPLACED`, `POST /api/warranties`, `PUT /api/warranties/{id}`
- `GET /api/returns`, `POST /api/returns` — Supports `REFUND`, `REPLACEMENT`, and `EXCHANGE` tied to original bill items with atomic stock & customer balance updates.
- `GET /api/expenses?start_date=&end_date=&category=`, `POST /api/expenses`, `DELETE /api/expenses/{id}` *(admin)*

### Inventory, Customers & Suppliers
- `GET /api/inventory`, `GET /api/inventory/transactions`, `POST /api/inventory/stock-in` *(admin)*, `POST /api/inventory/adjustment` *(admin)*
- `GET /api/customers`, `POST /api/customers`, `GET /api/customers/{id}` (includes invoices & warranties), `PUT /api/customers/{id}`, `POST /api/customers/{id}/settle`, `DELETE /api/customers/{id}` *(admin)*
- `GET /api/suppliers`, `POST /api/suppliers` *(admin)*, `GET /api/suppliers/{id}`, `PUT /api/suppliers/{id}` *(admin)*, `POST /api/suppliers/{id}/settle` *(admin)*, `DELETE /api/suppliers/{id}` *(admin)*

### Analytics & Settings
- `GET /api/analytics/dashboard` — Shop name, today's sales, today's profit, today's expenses, outstanding payments, expiring warranties count, weekly/monthly series, stock alerts, best sellers, recent transactions.
- `GET /api/analytics/sales`, `GET /api/analytics/products`, `GET /api/analytics/profit` (includes `total_expenses` & `net_profit_after_expenses`), `GET /api/analytics/export?format=csv|pdf`
- `GET /api/settings`, `PUT /api/settings` *(admin, includes printer config)*, `POST /api/settings/upload-qr` *(admin)*, `GET /api/settings/qr/{filename}`, `GET /api/settings/audit-logs`, `GET /api/settings/backup` *(admin)*, `POST /api/settings/restore` *(admin)*
