# RetailPro Electricals — Phase 1 Baseline Test Report (`TEST_REPORT.md`)

**Report Date:** 2026-12-10 (Phase 1 Baseline Prior to Cloud Hardening Edits)

---

## 1. Executed Test Suites (Verified Real Outputs)

| Suite | Command | Environment | Result | Notes |
|---|---|---|---|---|
| **Backend Pytest** | `.\backend\venv\Scripts\python.exe -m pytest backend\tests\test_api.py -v` | Python 3.13.15, local XAMPP MariaDB (`retailpro_test_db`) | **13 passed, 0 failed, 0 skipped** (`11.54s`) | Covers health, login/roles, product CRUD & barcodes, billing/GST/COGS/concurrent stock locking, customers/suppliers/analytics, inventory, images/QR, setup-admin lockout, electrical specs/warranties/returns/expenses/credit, multi-shop isolation, JWT refresh/revocation/409 conflicts. |
| **Android Unit Tests** | `.\gradlew.bat testDebugUnitTest --no-daemon` | Gradle 9.6.0, AGP 9.4.1, JDK 21 | **8 passed, 0 failed, 0 skipped** (`43s`) | `ExampleUnitTest`: 1/1 (`0.017s`); `RetailProUnitTest`: 7/7 (`1.062s`). Covers INR formatting, `Resource` wrapper, ESC/POS bytes, `ConnectionStatus`, `LoginResponse` + `ApiConfig`, and `ApiErrorClassifier`. |

---

## 2. Checks Not Executed in Phase 1 (Scheduled for Later Phases)

| Check | Status in Phase 1 | Planned Phase |
|---|---|---|
| Android Lint (`lintDebug` / `lintRelease`) | Not executed in Phase 1 | Phase 8 & 9 |
| Android Release Build & Signing (`assembleRelease`, `bundleRelease`) | Not executed in Phase 1 | Phase 9 |
| Cross-shop isolation exploit regression tests (`client_request_id` collision, `warranty.bill_id`, refresh access-token bypass, forgot-password bypass) | Identified in Audit; tests not yet added | Phase 6 & 8 |
| WorkManager / offline process-death sync tests | Not yet implemented | Phase 7 & 8 |
| Cloud production API health & live HTTPS round-trip tests | Not deployed (cloud credentials/provider pending user input) | Phase 3 / Post-Approval |
| Live Android Instrumentation (`RetailProUiTest` via `adb` on connected device `10BF1F0N9S0049H` or `Medium_Phone` emulator) | Not executed in Phase 1 (deferred to Phase 8) | Phase 8 |
