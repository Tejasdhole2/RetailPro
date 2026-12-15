# RetailPro – Installation & Setup Guide

## 1. Prerequisites

- **Android Studio** (with Android SDK API 24–37 and JDK 11+)
- **Python 3.11+**
- **MySQL 8.0+ or MariaDB 10.4+** (e.g., via XAMPP)

## 2. Database Setup

See [DATABASE_SETUP.md](DATABASE_SETUP.md) for full details. Quick start:

```powershell
# Load schema & seed catalog into MySQL/MariaDB
Get-Content database/schema.sql -Raw | C:\xampp\mysql\bin\mysql.exe -u root
Get-Content database/seed.sql -Raw | C:\xampp\mysql\bin\mysql.exe -u root
```

## 3. Flask Backend Setup

```powershell
cd backend
python -m venv venv
.\venv\Scripts\python.exe -m pip install -r requirements.txt
Copy-Item .env.example .env
# Edit .env to set DATABASE_URL, JWT_SECRET_KEY, and seed user credentials
.\venv\Scripts\python.exe seed.py
.\venv\Scripts\python.exe run.py
```

The backend runs on `http://0.0.0.0:5000` with API base `http://127.0.0.1:5000/api/`.

## 4. Android Application Setup (Android Studio)

1. Open `c:\Users\Asus\AndroidStudioProjects\MyApplication` in Android Studio.
2. Allow Gradle Sync to complete.
3. **Automatic Backend Connection**:
   - **Debug builds** automatically connect to your local Flask server internally (`10.0.2.2:5000` on Android Emulator, or `127.0.0.1:5000` via `adb reverse tcp:5000 tcp:5000` on a USB physical device) with no manual server setup in the app.
   - **Production Release builds** require passing your deployed HTTPS backend URL:
     ```powershell
     .\gradlew.bat assembleRelease -PPRODUCTION_API_URL="https://api.your-domain.com/api/"
     ```
4. Build debug APK:

```powershell
.\gradlew.bat assembleDebug
```

Generated Debug APK path: `app/build/outputs/apk/debug/app-debug.apk`.
