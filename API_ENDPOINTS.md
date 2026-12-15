# RetailPro Electricals — Phase 1 REST API Endpoint Inventory (`API_ENDPOINTS.md`)

**Audit Date:** 2026-12-10  
**Envelope:** `{"success": bool, "message": str, "data": any, "meta"?: {page, per_page, total, pages}}`  
**Auth Header:** `Authorization: Bearer <access_token>` (except public routes noted below)

---

## 1. Health & Onboarding / Auth (`/api`, `/api/auth`, `/api/users`)

| Method & Path | Auth | Pagination | Current Notes & Audit Findings |
|---|---|---|---|
| `GET /api/health` | Public | - | Executes `SELECT 1`; returns `200` healthy or `503`. |
| `GET /api/auth/setup-status` | Public | - | Checks if initial `users` count is `0`. |
| `POST /api/auth/setup-admin` | Public (lockout 403 once users exist) | - | Creates initial shop + owner + access/refresh JWTs. |
| `POST /api/auth/register-shop` | Public | - | Multi-tenant new shop + admin signup. |
| `POST /api/auth/login` | Public | - | Authenticates username/email + password. Missing rate limit. |
| `POST /api/auth/refresh` | Token | - | **Vulnerability:** falls back to Bearer header allowing access token -> refresh minting without revoking access token. Must require refresh token only. |
| `POST /api/auth/logout` | `@auth_required` | - | Revokes access `jti` and optional `refresh_token`. |
| `POST /api/auth/forgot-password` | Public | - | **Vulnerability:** resets password using receipt-visible `settings.phone`/`settings.email` without OTP/token or rate limiting. |
| `POST /api/auth/register` | Admin | - | Creates staff/admin in `current_shop_id()`. |
| `POST /api/auth/change-password` | `@auth_required` | - | Verifies current password; increments `token_version`. |
| `GET/PUT /api/auth/me` | `@auth_required` | - | Fetches or updates logged-in profile. |
| `GET /api/users`, `PUT /api/users/{id}` | Admin | Unpaginated | Lists/updates shop users. Needs optional pagination. |

## 2. Products, Categories & Media (`/api/products`, `/api/categories`)

| Method & Path | Auth | Pagination | Current Notes & Audit Findings |
|---|---|---|---|
| `POST /api/products/upload-image` | Admin | - | 5 MB limit; writes to `stored_images` DB table (needs object storage). |
| `GET /api/products/images/{key}` | **Public** | - | No auth/shop isolation; serves from `stored_images` or disk fallback. |
| `GET /api/categories`, `POST /api/categories` | Auth / Admin | Unpaginated | Per-shop categories. |
| `GET /api/products` | `@auth_required` | **Yes** (`1..100`, def 20) | Supports `search`, `category_id`, `low_stock`, `stock_status`, `brand`, `sort_by`. |
| `GET /api/products/barcode/{barcode}` | `@auth_required` | - | Scoped per shop, active products. |
| `GET /api/products/{id}` | `@auth_required` | - | Scoped per shop, active products. |
| `POST /api/products` | Admin | - | Idempotent via `client_request_id` (global UNIQUE risk); needs `int()` validation (`400` on invalid numbers). |
| `PUT /api/products/{id}` | Admin | - | Supports `expected_updated_at` (`409`), `add_stock`, editable `quantity`, row locking. |
| `DELETE /api/products/{id}` | Admin | - | Soft deletes (`is_active = False`). |

## 3. Billing & Sales (`/api/bills`, duplicate alias `/api/sales`)

| Method & Path | Auth | Pagination | Current Notes & Audit Findings |
|---|---|---|---|
| `POST /api/bills` | `@auth_required` | - | **Vulnerability (`billing.py:51`)**: `client_request_id` lookup lacks `shop_id=shop_id` (cross-shop data leak). Locks product rows, computes GST/discount/credit, creates warranties. |
| `POST /api/bills/{id}/collect-payment` | `@auth_required` | - | Records credit payment; lacks row locking on bill/customer. |
| `GET /api/bills` | `@auth_required` | **Yes** (`1..100`, def 20) | Filters `search`, `start_date`, `end_date` (needs date format validation), `customer_id`. |
| `GET /api/bills/{id}` | `@auth_required` | - | Returns bill details + items + payments. |
| `DELETE /api/bills/{id}` | Admin | - | Restores stock, reverses customer balances/loyalty, deletes bill/warranties. |
| `GET /api/bills/{id}/invoice` | `@auth_required` | - | Returns structured JSON or ReportLab PDF (`?format=pdf`). |

## 4. Inventory, Customers & Suppliers

| Method & Path | Auth | Pagination | Current Notes & Audit Findings |
|---|---|---|---|
| `GET /api/inventory` (alias `/api/stock`) | `@auth_required` | **Yes** (`1..100`, def 30) | Summary + paginated product stock list. |
| `GET /api/inventory/transactions` | `@auth_required` | **Yes** (`1..100`, def 30) | Filters `product_id`, `type`. |
| `POST /api/inventory/stock-in`, `/adjustment` | Admin | - | Row-locked stock mutations; needs strict `400` validation for invalid ints. |
| `GET/POST/PUT/DELETE /api/customers`, `/settle` | Auth / Admin (DEL) | **Yes** (list) | `client_request_id` idempotency, `expected_updated_at` 409 check. |
| `GET/POST/PUT/DELETE /api/suppliers`, `/settle` | Auth (GET) / Admin | **Unpaginated** | Has N+1 query per supplier in `list_suppliers()`; needs pagination + optimization. |

## 5. Operations, Analytics, Reports & Settings

| Method & Path | Auth | Pagination | Current Notes & Audit Findings |
|---|---|---|---|
| `GET/POST/PUT /api/warranties` | `@auth_required` | Unpaginated (cap 100) | **Vulnerability (`electrical.py:85`)**: `create_warranty` does not verify `bill_id` belongs to `shop_id`. |
| `GET/POST/DELETE /api/expenses` | Auth / Admin (DEL) | Unpaginated (cap 100) | Needs `YYYY-MM-DD` validation and pagination. |
| `GET/POST /api/returns` | `@auth_required` | Unpaginated (cap 100) | Needs `400` validation on bad ints and pagination. |
| `GET /api/analytics/{dashboard,sales,products,profit,summary,export}` | `@auth_required` | - | Also aliased under `/api/reports/{summary,daily,monthly,profit}`. `dashboard()` currently loads all historical shop bills into Python memory. |
| `GET/PUT /api/settings`, `upload-qr`, `qr/{key}`, `audit-logs`, `backup`, `restore` | Auth / Admin | Unpaginated (`audit-logs` cap 100) | `audit-logs` needs `@role_required("admin")`; `upload-qr` needs extension/MIME validation & object storage; `PUT /api/settings` needs `logo_base64`/logo storage & size limit. |
