# Starts MariaDB (XAMPP), ensures retailpro_db schema & seed users, sets adb reverse if connected, and runs Flask API.
$ErrorActionPreference = "Continue"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path

$mysqlExe = "C:\xampp\mysql\bin\mysqld.exe"
$mysqlIni = "C:\xampp\mysql\bin\my.ini"
$mysqlAdmin = "C:\xampp\mysql\bin\mysqladmin.exe"
$adbExe = "C:\Users\Asus\AppData\Local\Android\Sdk\platform-tools\adb.exe"

if (Test-Path $mysqlExe) {
    $listening = Get-NetTCPConnection -LocalPort 3306 -State Listen -ErrorAction SilentlyContinue
    if (-not $listening) {
        Write-Host "Starting XAMPP MariaDB on port 3306..."
        Start-Process -FilePath $mysqlExe -ArgumentList "--defaults-file=$mysqlIni" -WindowStyle Hidden
        for ($i = 0; $i -lt 15; $i++) {
            Start-Sleep -Seconds 1
            & $mysqlAdmin -u root ping 2>$null | Out-Null
            if ($LASTEXITCODE -eq 0) { break }
        }
    } else {
        Write-Host "MariaDB is already running on port 3306."
    }
}

Write-Host "Verifying schema and seed users (admin / staff)..."
& "$root\backend\venv\Scripts\python.exe" "$root\backend\seed.py"

if (Test-Path $adbExe) {
    $devices = & $adbExe devices 2>$null | Select-String "\tdevice$"
    foreach ($d in $devices) {
        $serial = ($d -split "\s+")[0]
        Write-Host "Configuring adb reverse tcp:5000 tcp:5000 for $serial..."
        & $adbExe -s $serial reverse tcp:5000 tcp:5000 2>$null
    }
}

Write-Host "Starting RetailPro Flask API on http://0.0.0.0:5000 ..."
& "$root\backend\venv\Scripts\python.exe" "$root\backend\run.py"
