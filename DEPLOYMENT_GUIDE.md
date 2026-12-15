# RetailPro Electricals — Cloud Deployment & Automatic Connection Guide

This guide explains how to deploy the **Cloud MySQL database**, **Flask REST API (HTTPS)**, **Database Administration Portal (`db-admin/`)**, and **Production Android App** (`com.retailpro.pos`) with zero manual server setup for end users.

---

## 1. Automatic Cloud Architecture

- **Android App (`app/`)**:
  - Uses `ApiConfig` (`BuildConfig.API_BASE_URL`) configured automatically at build time.
  - **Debug builds** (`app/src/debug/res/xml/network_security_config.xml`): Automatically route to local Flask development endpoints (`10.0.2.2:5000` on emulator, `127.0.0.1:5000` via `adb reverse` on USB device) internally without any user UI.
  - **Release builds** (`app/src/release/res/xml/network_security_config.xml`): Strictly **HTTPS-only** (`cleartextTrafficPermitted="false"`), zero localhost references, and zero user-facing URL fields.
- **Flask REST API (`backend/`)**:
  - Runs with **Gunicorn** (`backend/wsgi.py`, `backend/Procfile`, `backend/Dockerfile`, or `render.yaml`).
  - Handles JWT access + refresh token rotation/revocation, Argon2id password hashing, shop-level isolation, ACID billing transactions, rate limiting, and conflict detection.
- **Cloud MySQL Database**:
  - Stores relational tables (`database/schema.sql`) while product photos, shop logos, and payment QR codes are stored in external object storage (`media_assets` metadata registry).
  - **Never accessed directly by the Android app**—all database operations go through authenticated HTTPS Flask APIs.

---

## 2. Step 1 — Create an Online Cloud MySQL Database

Choose a managed MySQL 8.x / MariaDB 10.4+ provider (e.g., **Aiven**, **Railway**, **AWS RDS**, **DigitalOcean Managed MySQL**, or **Hostinger**):

1. Create a database named `retailpro_db` with `utf8mb4` character set.
2. Enable TLS/SSL on the database and download the provider's CA certificate if required.
3. Apply `database/schema.sql` (or let `AUTO_INIT_DB=true` initialize it on first boot). For existing databases, run `database/migrations/002_auth_sync_upgrade.sql` and `database/migrations/003_multi_shop_object_storage_indexes.sql`.
4. Create a least-privilege application DB user for Flask and a separate DBA user for `db-admin/`.

---

## 3. Step 2 — Deploy the Flask Backend Over HTTPS

Deploy `backend/` to **Render** (`render.yaml`), **Railway**, **Fly.io**, or **Docker**.

### Required Production Environment Variables (Never Commit Secrets)

- **`FLASK_ENV=production`** — Enables production strictness (`DATABASE_URL` and `JWT_SECRET_KEY` are mandatory; startup fails cleanly if missing).
- **`DATABASE_URL=mysql+pymysql://DB_USER:DB_PASSWORD@DB_HOST:DB_PORT/retailpro_db?charset=utf8mb4`** — Required in production (never falls back to `127.0.0.1`). Any `?ssl-mode=REQUIRED|VERIFY_CA|VERIFY_IDENTITY` query parameter supplied by providers (e.g., Aiven/DigitalOcean) is stripped before PyMySQL connects and automatically activates verified TLS.
- **`DB_SSL_REQUIRED=true`** — Forces verified TLS (`ssl.CERT_REQUIRED`, `check_hostname=True`) on the MySQL connection even if `ssl-mode` is omitted from `DATABASE_URL`.
- **`DB_SSL_CA=/path/to/ca.pem`** *(required only if your cloud MySQL uses a private/provider CA)* — Path to the CA certificate bundle passed to `ssl.create_default_context(cafile=...)`.
- **`JWT_SECRET_KEY=<random-64-char-secret>`** — Required in production across Gunicorn workers for HS256 JWT signing.
- **Database Pool & App Options (Recommended Defaults)**:
  - `DB_POOL_SIZE=4` *(default `4` per worker)*
  - `DB_MAX_OVERFLOW=2` *(default `2` per worker)*
  - `DB_POOL_TIMEOUT=30`, `DB_POOL_RECYCLE=280`
  - `AUTO_INIT_DB=true`
  - `JWT_ACCESS_EXPIRY_MINUTES=60`, `JWT_REFRESH_EXPIRY_DAYS=30`
  - `CORS_ORIGINS=https://your-admin-domain.com`
- **Object Storage Settings (Product Images, Shop Logos, QR Codes)**:
  - `OBJECT_STORAGE_BACKEND=s3` *(or `filesystem` for persistent disk mount)*
  - When `OBJECT_STORAGE_BACKEND=s3` (AWS S3, Cloudflare R2, Supabase Storage S3, MinIO):
    - `S3_BUCKET=<your-bucket-name>`
    - `S3_REGION=<region>` *(e.g. `ap-south-1`)*
    - `S3_ENDPOINT_URL=<optional-custom-s3-endpoint>`
    - `AWS_ACCESS_KEY_ID=<access-key>`
    - `AWS_SECRET_ACCESS_KEY=<secret-key>`
    - `S3_PUBLIC_BASE_URL=<optional-cdn-base-url>`
  - When `OBJECT_STORAGE_BACKEND=filesystem`:
    - `OBJECT_STORAGE_DIR=/var/data/retailpro_objects` *(persistent volume path)*

Verify the live HTTPS endpoint:
```text
https://<your-deployed-backend-domain>/api/health
```
Expected response: `{"success": true, "data": {"status": "healthy", "database": "connected"}}`.

---

## 4. Step 3 — Build the Production Android App (APK / AAB)

Because RetailPro removes all manual server configuration screens, **release builds fail if `PRODUCTION_API_URL` is not provided**. Pass your live HTTPS backend URL at build time via `-PPRODUCTION_API_URL`:

```powershell
# Production Release APK
.\gradlew.bat assembleRelease -PPRODUCTION_API_URL="https://api.your-deployed-domain.com/api/"

# Production Play Store AAB
.\gradlew.bat bundleRelease -PPRODUCTION_API_URL="https://api.your-deployed-domain.com/api/"
```

Debug builds (`.\gradlew.bat assembleDebug`) and Android Studio Gradle sync continue to work without `-PPRODUCTION_API_URL`. On release builds, Gradle validates that `PRODUCTION_API_URL` is non-empty, uses `https://`, and contains no `localhost`, `127.0.0.1`, `10.0.2.2`, `.local`, or private LAN IP addresses.

### First-Time User Experience
1. Install RetailPro on Android.
2. Open the app -> tap **New Shop? Register Business Account** (or **Sign In** with existing credentials).
3. RetailPro automatically connects to the cloud backend, restores JWT sessions across restarts, caches data in Room, and synchronizes pending offline records automatically when connectivity returns.

---

## 5. Step 4 — Deploy the Database Administration Portal (`db-admin/`)

See [db-admin/README.md](db-admin/README.md) for configuring the isolated **phpMyAdmin over HTTPS + HTTP Basic Auth + IP Allowlist** portal and automated `mysqldump` backups.

---

## 6. Step 5 — Live Web Admin Console (`web-admin/`) & Firebase Setup

RetailPro preserves MySQL + Flask as the transactional core while supporting **Google Firebase** just like modern live Android + Web Admin workflows:

1. **Firebase Project & `google-services.json` (Android Push, Analytics & Crashlytics)**:
   - Open [Firebase Console](https://console.firebase.google.com/) -> create/select a project -> add an Android app with package name **`com.retailpro.pos`**.
   - Download **`google-services.json`** and place it at `app/google-services.json` *(Gradle enables `com.google.gms.google-services` and `com.google.firebase.crashlytics` automatically when this file exists; local builds still succeed without it)*.
   - Push notifications (`RetailProFirebaseMessagingService`) subscribe automatically to per-shop topics (`shop_<shop_id>`).

2. **Web Admin Console (`web-admin/`)**:
   - **Built-in on Flask:** Once Flask runs locally (`http://127.0.0.1:5000/admin`) or on Render (`https://<your-service>.onrender.com/admin`), sign in directly with your Shop Admin credentials.
   - **Standalone on Firebase Hosting (`firebase.json`):**
     ```powershell
     npm install -g firebase-tools
     firebase login
     firebase init hosting   # select your Firebase project; keep public dir "web-admin"
     firebase deploy --only hosting
     ```
   - Ensure `CORS_ORIGINS` on Render includes your Firebase Hosting origin (`https://<project-id>.web.app,https://<project-id>.firebaseapp.com`).

