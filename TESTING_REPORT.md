# RetailPro Electricals – Testing & Quality Assurance Report

## 1. Test Environment

- **Android Build**: Gradle 9.6.0, AGP 9.4.1, JDK 21, `compileSdk 37`, `minSdk 24`, `targetSdk 37`
- **Backend**: Python 3.13.15, Flask 3.1.3, SQLAlchemy, PyMySQL 1.2.4, PyJWT 2.15.1, ReportLab 5.1.3
- **Database**: MariaDB (`retailpro_test_db`, 22 tables including `revoked_tokens`)

---

## 2. Backend API & Database Tests (`pytest`)

Command executed (with MariaDB running):
```powershell
.\backend\venv\Scripts\python.exe -m pytest backend\tests\test_api.py -v
```
Result: **13 passed in 8.93s** (`0` failed, `0` skipped).

| Test Case | Coverage | Status |
|---|---|---|
| `test_health_check` | Verifies `/api/health` and live MariaDB connection | PASSED |
| `test_auth_login_and_role_permissions` | Invalid login (`401`), `/api/auth/me`, staff blocked (`403`) on admin endpoints, change password + re-login | PASSED |
| `test_product_crud_auto_barcode_and_duplicate_check` | Auto-generated 13-digit EAN-13 barcode, barcode lookup, duplicate barcode rejection (`409`), update & soft delete | PASSED |
| `test_billing_calculations_discount_gst_and_stock` | Insufficient stock fails (`409`) leaving stock intact; multi-item bill with 10% discount + per-item GST; idempotency (`client_request_id`); invoice JSON + PDF (`%PDF`); dashboard & profit COGS; CSV export | PASSED |
| `test_concurrent_billing_stock_safety` | 2 concurrent threads attempting to buy 3 units each from 5 units in stock -> `[201, 409]`, final stock `2` | PASSED |
| `test_customers_suppliers_and_analytics_endpoints` | Customer & supplier CRUD, customer invoice history, supplier product report, sales & inventory valuation analytics | PASSED |
| `test_inventory_stock_in_adjustment_and_settings` | Stock-in purchase entry, negative adjustment rejection (`400`), stock adjustment, shop settings update | PASSED |
| `test_product_image_upload_and_empty_dashboard` | Empty DB dashboard (`0` products), base64 product image upload & serving | PASSED |
| `test_delete_bill_restores_stock_and_qr_upload` | Payment QR upload/serving, `ONLINE` billing, and `DELETE /api/bills/{id}` restoring sold stock | PASSED |
| `test_setup_admin_blocked_when_users_exist_and_works_on_fresh_db` | First-owner setup lockout (`403`) when users exist, and fresh DB admin creation | PASSED |
| `test_electrical_specs_warranties_returns_expenses_and_credit_billing` | Electrical specs, partial/credit billing, auto warranty registration, sales return (`REFUND`), payment collection, expenses, audit logs, and refresh/logout | PASSED |
| `test_multi_shop_isolation_and_forgot_password` | Multi-shop isolation (`POST /api/auth/register-shop`) and verified password reset (`/api/auth/forgot-password`) | PASSED |
| `test_jwt_refresh_rotation_revocation_and_sync_conflict` | Access/refresh token pair, refresh token rejected on API routes (`401`), expired token rejected (`401`), refresh rotation & old token revocation (`401`), logout revoking both access & refresh tokens, idempotent product/customer sync (`client_request_id`), `expected_updated_at` conflict (`409`), and transaction rollback leaving stock unchanged | PASSED |

---

## 3. Android Unit Tests (`JUnit`)

Command executed:
```powershell
.\gradlew.bat testDebugUnitTest --no-daemon
```
Result: **8/8 tests PASSED** (`ExampleUnitTest`: 1/1, `RetailProUnitTest`: 7/7, `0` skipped, `0` failures).

| Test Case | Coverage | Status |
|---|---|---|
| `currencyFormattingUsesIndianGrouping` | Verifies Indian `₹1,23,456.78` grouping & `₹0.00` | PASSED |
| `compactCurrencyFormatsLakhs` | Verifies compact `₹2.50L` formatting | PASSED |
| `resourceWrapperStatesAreAccurate` | Verifies `Resource` LOADING / SUCCESS / ERROR states | PASSED |
| `escPosThermalReceiptFormats58And80Mm` | Verifies ESC/POS 58mm and 80mm receipt formatting bytes | PASSED |
| `connectionStatusHeadlinesAreUserFriendlyAndUrlFree` | Verifies `Connected`, `Synchronizing...`, `Offline`, `Connection Error`, and `Checking connection...` labels contain no URLs | PASSED |
| `loginResponsePrefersAccessTokenAndApiConfigResolves` | Verifies `LoginResponse` token resolution and `ApiConfig.getBaseUrl()` | PASSED |
| `apiErrorClassifierHidesTechnicalDetailsAndDetectsTransientFailures` | Verifies HTTP 5xx/401/409 classification and calm `Connection temporarily unavailable` messaging without leaking SQL/URLs | PASSED |
| `addition_isCorrect` | Baseline JUnit sanity check | PASSED |

---

## 4. Android Build, Release Packaging & Binary Verification (`APK` & `AAB`)

Command executed:
```powershell
.\gradlew.bat testDebugUnitTest assembleDebug assembleRelease bundleRelease compileDebugAndroidTestJavaWithJavac --no-daemon
```
Result: **BUILD SUCCESSFUL** (`lintVitalRelease`, `minifyReleaseWithR8`, and `compileDebugAndroidTestJavaWithJavac` passed).

- **Debug APK**: `app/build/outputs/apk/debug/app-debug.apk`
- **Release APK (R8 minified, unsigned)**: `app/build/outputs/apk/release/app-release-unsigned.apk` *(pass `-PPRODUCTION_API_URL="https://..."` and signing config for store release)*
- **Release App Bundle (AAB, unsigned)**: `app/build/outputs/bundle/release/app-release.aab`
- **Release Binary Inspection (`app-release-unsigned.apk`)**:
  - Verified compiled release `BuildConfig.java` uses HTTPS-only `API_BASE_URL` with `DEV_DEVICE_API_URL = ""` and `IS_PRODUCTION_URL_CONFIGURED = false` (until `-PPRODUCTION_API_URL` is supplied).
  - Verified `res/xml/network_security_config.xml` and compiled `.dex` contain zero `127.0.0.1`, `10.0.2.2`, `Online / Server Setup`, or `USB Phone` strings.
- **Note on Live UI Instrumentation (`RetailProUiTest`)**: `compileDebugAndroidTestJavaWithJavac` compiled cleanly; end-to-end Espresso execution on a live device/emulator against a running backend was not run in this session so existing device data was preserved.
