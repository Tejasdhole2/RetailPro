# RetailPro Electricals — Phase 1 Project Audit (`PROJECT_AUDIT.md`)

**Audit Date:** 2026-12-10  
**Scope:** Complete inspection of Android (`app/`, `gradle/`), Flask Backend (`backend/`), Database (`database/`), Admin Stack (`db-admin/`), and Deployment Configuration (`render.yaml`, `backend/Dockerfile`, `backend/Procfile`, `start_local_backend.ps1`).

---

## 1. System Overview & Current Stack

| Layer | Technology & Observed Versions |
|---|---|
| **Android App** | Java (JDK 11 source), `com.retailpro.pos` (`namespace com.example.myapplication`), `minSdk 24`, `compileSdk 37`, `targetSdk 37`, `versionCode 1`, `versionName 1.0.0`, Gradle 9.6.0, AGP 9.4.1 |
| **Android UI / Arch** | ViewBinding, Material 3 (`1.14.0`), AppCompat (`1.8.0`), Navigation (`2.8.5`), Lifecycle ViewModel/LiveData (`2.8.7`), CameraX (`1.4.1`), ML Kit Barcode (`17.3.0`), ZXing (`3.5.3`), MPAndroidChart (`v3.1.0`) |
| **Local Storage / Net** | Room (`2.6.1`, `retailpro_cache.db`, v5, 6 entities), Retrofit (`2.11.0`), OkHttp (`4.12.0`), Gson (`2.11.0`) |
| **Backend API** | Python 3.13.15, Flask (`3.1.3`), Flask-SQLAlchemy (`3.1.1`), Flask-Cors (`6.0.5`), PyMySQL (`1.2.4`), PyJWT (`2.15.1`), Werkzeug (`3.1.9`), ReportLab (`5.1.3`), Gunicorn (`23.0.0`) |
| **Database** | MySQL 8.x / MariaDB 10.4+ (`InnoDB`, `utf8mb4`), 22 tables + 2 compatibility views |
| **DB Admin Stack** | Isolated Docker Compose (`db-admin/`): phpMyAdmin 5.2 + Nginx 1.27 TLS + HTTP Basic Auth + automated `mysqldump` |

---

## 2. Existing Application Features

1. **Multi-Shop Onboarding & Auth**: First-run setup (`POST /api/auth/setup-admin`), independent shop signup (`POST /api/auth/register-shop`), JWT login/refresh/logout (`LoginActivity`, `RegisterShopActivity`, `SplashActivity`), password change/reset.
2. **Dashboard (`DashboardFragment`)**: Live today sales, profit, bills count, customer outstandings, low/out-of-stock alerts, expiring warranties, weekly/monthly bar charts, live connection status banner.
3. **POS Billing (`BillingFragment`, `BarcodeScannerActivity`, `InvoiceActivity`, `BillsHistoryActivity`)**: CameraX + ML Kit barcode scan, live search, proportional discounts, GST calculation, Cash/UPI/Credit/Partial payments, serial capture, auto-warranty creation, `PdfDocument` export, 58mm/80mm ESC/POS thermal receipt printing, offline bill queuing (`PENDING SYNC`).
4. **Products & Inventory (`ProductsFragment`, `InventoryActivity`)**: Electrical specs (`brand`, `model_number`, `voltage`, `wattage`, `warranty_months`, `serial_number`), auto EAN-13 barcode, image upload/display, inline stock increase (`+Qty`) & edit, stock-in purchases, manual adjustments, movement ledger.
5. **Customers & Suppliers (`CustomersActivity`, `SuppliersActivity`)**: CRUD, Room offline cache, loyalty points, due settlement, invoice/warranty history.
6. **Electrical Operations & Settings (`WarrantiesActivity`, `ReturnsActivity`, `ExpensesActivity`, `AuditLogsActivity`, `StaffActivity`, `SettingsActivity`)**: Warranties, returns/refunds/replacements, expense tracking, audit logs, staff permissions, 12-section settings, JSON backup/restore.

---

## 3. Retrofit, OkHttp, Room & Sync Audit

- **Endpoint Resolution (`ApiEndpointProvider`)**:
  - Debug source set routes internally to `BuildConfig.API_BASE_URL` (`10.0.2.2:5000`), `DEV_DEVICE_API_URL` (`127.0.0.1:5000`), or `DEV_LAN_API_URL` (auto-detected LAN IPv4).
  - Release source set enforces `https://` in `BuildConfig.API_BASE_URL` and drops `DEV_*` strings, defaulting to placeholder `https://api.retailpro-electricals.example/api/` when `-PPRODUCTION_API_URL` is omitted.
- **OkHttp / Retrofit (`RetrofitClient.java`)**:
  - Attaches `Authorization: Bearer <token>` on non-public endpoints and uses `TokenRefreshAuthenticator` (`REFRESH_LOCK`) for transparent 401 refresh.
  - **Gap**: `ImageLoader.java:64-93` uses raw `HttpURLConnection` rather than `RetrofitClient` OkHttp and explicitly accepts `http://` URLs (`line 65`) even in release builds.
- **Room (`AppDatabase.java` v5)**:
  - Stores `ProductEntity`, `CustomerEntity`, `SupplierEntity`, `ShopSettingsEntity`, `PendingBillEntity`, `PendingSyncEntity`.
  - **Risk**: `AppDatabase.java:38` uses `.fallbackToDestructiveMigration()`, which would wipe queued `pending_bills` / `pending_sync_queue` on schema bumps.
  - **Risk**: `RetailRepository.updateCustomer` (`L831`) and `updateSupplier` (`L932`) pass `expectedUpdatedAt = null` instead of reading the cached `updatedAt` timestamp.
- **Background Synchronization (`SyncManager.java`)**:
  - Uses `ConnectivityManager.NetworkCallback` while process is alive, plus `ConnectionStatusManager` (`2s–30s` backoff).
  - **Missing Requirement**: Android **WorkManager** (`androidx.work:work-runtime`) is not implemented, so pending offline bills/mutations queued before OS process death do not run until the app is reopened.

---

## 4. Hardcoded Localhost / Private IP / Dev Environment Findings

- `app/build.gradle.kts:33,35,48`: Debug `BuildConfig` URLs (`10.0.2.2`, `127.0.0.1`, build-host LAN IP). *(Verified absent from release APK/code except build guard at L69-70.)*
- `app/src/debug/java/.../ApiEndpointProvider.java`: Debug-only health probes for localhost/LAN endpoints.
- `app/src/release/` and `app/src/main/`: **Zero** hardcoded localhost/LAN IP endpoints (only `ImageLoader.java:65` `http://` acceptance needs tightening).
- `backend/app/config.py:10,54,60`: Localhost empty-password root MySQL fallback (`127.0.0.1:3306`) and hardcoded `TestConfig.JWT_SECRET_KEY`.
- `backend/.env`: Local MySQL & seed passwords present on disk; `backend/Dockerfile:8` copies `backend/` without a `.dockerignore`, risking bundling `.env`, `venv/`, `tests/`, and `uploads/`.
- `backend/tests/conftest.py:20` & `start_local_backend.ps1`: Local `127.0.0.1` MySQL / XAMPP / local Windows ADB paths (test/dev tooling only).

---

## 5. Code Cleanup, Unused Dependencies & Artifacts Identified

| Category | Verified Findings |
|---|---|
| **Backend Unused Imports/Helpers** | `backend/tests/conftest.py:12` (`Customer`, `Product` unused); `backend/app/utils/auth.py:67-68` (`decode_access_token` dead); `backend/app/config.py:40` (`JWT_EXPIRY_HOURS` unused). |
| **Backend Unused/Misplaced Deps** | `requests==2.34.2` unused in `backend/requirements.txt`; `pytest==9.2.0` included in production `requirements.txt`; missing `argon2-cffi` (for Argon2id) and `boto3`/object storage SDK if S3/R2 is configured. |
| **Backend Duplicate Code/Artifacts** | Blueprint double mounts (`/api/sales`, `/api/stock`, duplicate report routes); shop seed logic duplicated across `app/__init__.py`, `routes/auth.py`, `seed.py`; dummy 12-14 byte test `.jpg` files in `backend/uploads/products/` and `backend/uploads/qr/`. |
| **Android Unused Dependencies / Scope** | `okhttp-logging` shipped via `implementation` instead of `debugImplementation`; `activity-ktx` used in a Java-only codebase. |
| **Android Dead Methods** | `ApiService`: `createCategory`, `getProduct`, `getBill`; `RetailRepository`: `checkHealth`, `createBill`, `deletePendingBill`, `deletePendingSyncOp`, `collectBillPayment`, `createWarranty`; `ProductsViewModel`: 3-arg `loadProducts`; `SessionManager`: 2-arg `saveLogin`, `getUserId`; `ConnectionStatusManager`: `getCurrentStatus`, `isInCooldown`; `ApiErrorClassifier`: `isTransientConnectionFailure`. |
| **Android Unused Resources** | `strings.xml` (+ `values-hi`, `values-mr`): `status_*` (4 keys), `action_*` (6 keys), `cd_scan_barcode`, `cd_product_barcode`; `dimens.xml`: 11 unused spacing/text tokens. `BLUETOOTH_SCAN` and `BLUETOOTH_ADMIN` permissions are unused for discovery. |

---

## 6. Cloud Readiness Blockers Requiring Action / User Input

1. **Public Cloud Hosting & Database Provisioning**: No cloud backend is currently deployed or verified live from this workspace (`render.yaml`, `Dockerfile`, `Procfile` exist as un-deployed templates; no `flyctl`/`railway`/`render`/`aws`/`gcloud` CLI credentials exist on host). Cloud hosting credentials / deployed HTTPS base URL / cloud DB & object storage credentials (or approval to use a specific provider) will be needed before live cloud deployment can be executed.
2. **Release Signing Keystore**: `app/build.gradle.kts` has no `signingConfigs` block; store release APKs are currently unsigned (`app-release-unsigned.apk`).
3. **Database Binary Blobs**: `stored_images` (`LONGBLOB`) and `shop_settings.logo_base64` (`LONGTEXT`) currently store binary images directly in MySQL instead of external object storage.
