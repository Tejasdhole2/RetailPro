# RetailPro – Smart Shop Management & Barcode Billing System

**RetailPro** is a full-stack Android POS, inventory, billing, and shop analytics solution built with **Java (Android Studio, XML, Material Design 3, Jetpack MVVM, Room, Retrofit, CameraX + ML Kit, ZXing, MPAndroidChart)** and a **Python Flask + SQLAlchemy + MySQL/MariaDB** REST backend.

Designed for shop owners and staff of **all age groups**—including elderly shopkeepers—RetailPro prioritizes large touch targets (`>=48dp`), high-contrast colors, readable typography with adjustable font scaling, clear icons with text labels, confirmation dialogs before destructive actions, and simple English throughout.

## Key Modules

1. **Authentication & Role-Based Access** (`admin` / `staff` roles, JWT auth, Werkzeug password hashing, change password, logout).
2. **Live Dashboard** (today's sales, total revenue, bills count, total products, available stock, low-stock alerts, best-selling products, recent transactions, and quick-action buttons).
3. **Product Management** (CRUD, search, category filters, auto-generated unique EAN-13 barcodes, duplicate barcode prevention, ZXing barcode label display & printing).
4. **ML Kit Barcode Scanner** (CameraX + Google ML Kit supporting EAN-13, EAN-8, UPC-A, UPC-E, Code 128, Code 39, debounce protection, camera permission handling, and manual barcode fallback).
5. **POS Billing** (barcode scan or manual search, cart +/-/remove, customer selection, discount %, GST calculation validated authoritatively by backend, Cash/UPI/Card/Other payments, idempotent billing requests, atomic transactional stock deduction).
6. **PDF Invoices & Receipts** (on-screen tax invoice, Android `PdfDocument` generation, share PDF, print receipt, and Bills History reprinting).
7. **Inventory Management** (stock summary, low/out-of-stock filters, supplier-linked stock-in purchases, manual stock adjustments with required reason, stock movement ledger).
8. **Customer & Supplier Management** (CRUD, purchase history, customer previous invoices, supplier-wise purchase reports).
9. **Sales Analytics & Reports** (MPAndroidChart sales bar chart and payment breakdown pie chart, daily/weekly/monthly/yearly periods, date range filters, net profit & margin from recorded purchase costs, inventory valuation, CSV & PDF export).
10. **Settings & Accessibility** (shop info, GSTIN, default GST, `₹` Indian Rupee formatting, font scaling Normal/Large/XL, Light/Dark theme, low-stock notification toggle, JSON backup & restore).

## Quick Links

- [INSTALLATION.md](INSTALLATION.md)
- [DATABASE_SETUP.md](DATABASE_SETUP.md)
- [DEPLOYMENT_GUIDE.md](DEPLOYMENT_GUIDE.md)
- [API_DOCUMENTATION.md](API_DOCUMENTATION.md)
- [PROJECT_STRUCTURE.md](PROJECT_STRUCTURE.md)
- [TESTING_REPORT.md](TESTING_REPORT.md)
