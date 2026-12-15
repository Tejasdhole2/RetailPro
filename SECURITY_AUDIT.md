# RetailPro Electricals — Phase 1 Security Audit (`SECURITY_AUDIT.md`)

**Audit Date:** 2026-12-10  
**Scope:** Multi-tenant isolation, authentication/JWT lifecycle, password hashing, transport security, backend input/resource controls, Android Keystore/backup/manifest posture.

---

## 1. Critical & High-Severity Findings

### [CRITICAL-01] Cross-Shop Bill Data Leak via `client_request_id`
- **Location:** `backend/app/routes/billing.py:51`, `backend/app/models.py:351`, `database/schema.sql:217`
- **Finding:** `POST /api/bills` executes `Bill.query.filter_by(client_request_id=client_request_id).first()` **without** `shop_id=shop_id`. Because `bills.client_request_id` is globally `UNIQUE`, if Shop B submits a `client_request_id` used by Shop A, Shop A's bill (invoice, customer details, totals, items) is returned to Shop B.
- **Collision Bug (`products`, `customers`, `suppliers`)**: `products.py:188`, `customers.py:78`, and `suppliers.py:69` check `shop_id`, so a cross-shop UUID collision instead raises an unhandled `IntegrityError` (HTTP 500) due to global `UNIQUE` on `client_request_id`.
- **Remediation:** Replace global `UNIQUE` on `client_request_id` with composite `UNIQUE (shop_id, client_request_id)` across `bills`, `products`, `customers`, `suppliers` and always scope lookup queries by `shop_id`.

### [CRITICAL-02] JWT Refresh Endpoint Accepts Access Tokens Without Revocation
- **Location:** `backend/app/routes/auth.py:194-234`
- **Finding:** When `refresh_token` is absent from the JSON body, `refresh_token()` falls back to `Authorization: Bearer <token>` with `expected_type = None` (`L204`). Any active **access token** can be exchanged at `POST /api/auth/refresh` for a brand-new 30-day refresh token + new access token, and `L230` (`if payload.get("type") == "refresh": revoke_token_payload(payload)`) does **not** revoke the submitted access token.
- **Remediation:** Strictly require `expected_type="refresh"` on `/api/auth/refresh` from explicit refresh tokens only; reject `type="access"` tokens with `401`.

### [CRITICAL-03] Forgot-Password Reset Bypass Using Shop Receipt Contact Info
- **Location:** `backend/app/routes/auth.py:259-290`
- **Finding:** `POST /api/auth/forgot-password` validates `username` + `contact` against `user.email`, `user.phone`, **`settings.email`**, or **`settings.phone`** (`L276-282`) with zero rate limiting and no OTP/token verification. Because shop phone/email appear on every printed customer bill, any external person who sees a receipt and guesses/knows a username (e.g. `admin`) can reset the owner's password.
- **Remediation:** Never accept `settings.phone`/`settings.email` as password reset proof, rate-limit strictly, and require authenticated admin reset or verified out-of-band OTP/token flow (never unauthenticated receipt-public data).

### [HIGH-01] Cross-Shop `bill_id` Linkage in Warranty Creation
- **Location:** `backend/app/routes/electrical.py:85`, `backend/app/models.py:609`
- **Finding:** `POST /api/warranties` stores client-supplied `bill_id` without verifying that the bill belongs to `current_shop_id()`. A malicious user in Shop B can attach Shop A's `bill_id` and read Shop A's `invoice_number` via `Warranty.to_dict()`.
- **Remediation:** Verify `Bill.query.filter_by(id=bill_id, shop_id=shop_id).first()` (`product_id` and `customer_id` are already checked; apply the same rule to `bill_id`).

### [HIGH-02] PyMySQL TLS Verification Silently Disabled on `DB_SSL_REQUIRED=true`
- **Location:** `backend/app/config.py:28-33`, `render.yaml:18-19`
- **Finding:** When `DB_SSL_REQUIRED=true` without `DB_SSL_CA`, `config.py:33` passes `connect_args={"ssl": {"ssl_mode": "REQUIRED"}}`. `PyMySQL==1.2.4` ignores `"ssl_mode"` and creates an SSL context with `verify_mode = ssl.CERT_NONE` and `check_hostname = False`, leaving cloud MySQL traffic vulnerable to MITM.
- **Remediation:** Pass a real `ssl.create_default_context()` (`cafile=DB_SSL_CA` when supplied) with `check_hostname=True` and `verify_mode=ssl.CERT_REQUIRED`.

### [HIGH-03] Missing Rate Limiting, `MAX_CONTENT_LENGTH`, & Proxy-Aware Client IP
- **Location:** `backend/app/__init__.py`, `backend/app/config.py`, `backend/app/routes/settings.py:122`
- **Finding:**
  - Zero rate limiting on `/api/auth/login`, `/api/auth/register-shop`, `/api/auth/forgot-password`, `/api/auth/refresh`.
  - No Flask `MAX_CONTENT_LENGTH` limit; `PUT /api/settings` accepts unbounded `logo_base64`.
  - No `werkzeug.middleware.proxy_fix.ProxyFix`, so `AuditLog.ip_address` records the reverse proxy IP rather than the client IP in cloud deployments.
  - `CORS_ORIGINS` defaults to `*`.

---

## 2. Medium-Severity Findings

| ID | Location | Finding & Impact |
|---|---|---|
| **MED-01** | `backend/app/routes/auth.py:3`, `requirements.txt` | Passwords currently use Werkzeug default (`scrypt`), not **Argon2id** as preferred for public production hardening. |
| **MED-02** | `backend/app/routes/products.py:64-73`, `settings.py:65-74` | `GET /api/products/images/<filename>` and `GET /api/settings/qr/<filename>` are unauthenticated and un-scoped by `shop_id`. `upload_payment_qr` also lacks an image extension/MIME allowlist. |
| **MED-03** | `backend/app/routes/settings.py:151` | `GET /api/settings/audit-logs` uses `@auth_required` instead of `@role_required("admin")`, letting `staff` inspect admin audit logs. |
| **MED-04** | `backend/app/config.py:38-39` | Missing `JWT_SECRET_KEY` env var generates a per-process random secret (`os.urandom(32).hex()`), breaking auth across multi-worker Gunicorn (`--workers 2`). |
| **MED-05** | `app/src/main/res/xml/backup_rules.xml`, `data_extraction_rules.xml` | Room DB `retailpro_cache.db` (containing customer phones/addresses/balances, supplier GSTINs, pending bills) is **not** excluded from `allowBackup` / cloud backup / device transfer. |
| **MED-06** | `app/src/main/java/.../util/SessionManager.java:111-125` | `clearSession()` on logout leaves `retailpro_cache.db` master tables and `last_username` populated on disk, creating multi-operator / cross-shop data exposure on shared POS tablets. |
| **MED-07** | `app/src/main/AndroidManifest.xml:50-54` | `LoginActivity` has `android:exported="true"` with no `<intent-filter>`. Also unused `BLUETOOTH_SCAN` & `BLUETOOTH_ADMIN` permissions are requested. |
| **MED-08** | `app/src/main/java/.../util/ImageLoader.java:65` | Uses raw `HttpURLConnection` accepting `http://` URLs in release builds instead of enforcing HTTPS via `RetrofitClient` / `BuildConfig.DEBUG` check. |
| **MED-09** | `app/build.gradle.kts:81-84` | `optimization { packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**") }` leaves `com.example.myapplication.**` un-obfuscated in release, and `okhttp-logging` uses `implementation` rather than `debugImplementation`. Plus `PRODUCTION_API_URL` validation only blocks `localhost`/`127.0.0.1`/`10.0.2.2`, not RFC1918 LAN IPs (`192.168.x.x`, `10.x.x.x`). |
| **MED-10** | `backend/Dockerfile:8` | Missing `.dockerignore` allows `.env`, `venv/`, `tests/`, and `uploads/` to be baked into Docker container images. |

---

## 3. Low / Informational Observations

- **Token Cleanup (`revoked_tokens`)**: Expired revoked token entries accumulate indefinitely with no scheduled/periodic purge.
- **Unchecked `User.permissions`**: `users.permissions` is returned in JSON (`models.py:107`) but `@role_required` only checks role name (`admin`/`staff`).
- **Silent Encryption Failure (`SessionManager.java:56-65`)**: If `SecureTokenStore.encrypt()` returns `null`, `SessionManager` skips updating the preference without failing/clearing the previous token.
- **Android Logging**: **Pass** — zero `android.util.Log` or `System.out` calls leak tokens/PII; `HttpLoggingInterceptor` redacts `Authorization`/`Cookie` headers and uses `Level.NONE` in release.
- **SQL Injection Posture**: **Pass (Parameterized)** — Backend queries use SQLAlchemy ORM filters/bindings (except raw `YYYY-MM-DD` date parsing which needs strict format validation so invalid dates return `400` instead of `500`).
