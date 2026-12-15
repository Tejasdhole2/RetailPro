# RetailPro – Project Structure

```text
MyApplication/
├── app/                                      # Android Application (Java + XML)
│   ├── build.gradle.kts                      # Dependencies: Material 3, Room, Retrofit, ML Kit, CameraX, ZXing, MPAndroidChart
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/example/myapplication/
│       │   │   ├── RetailProApp.java
│       │   │   ├── MainActivity.java
│       │   │   ├── data/
│       │   │   │   ├── local/                # Room database, DAOs, and cached entities
│       │   │   │   ├── model/                # Retrofit request & response DTOs
│       │   │   │   ├── remote/               # ApiService & RetrofitClient with Auth interceptor
│       │   │   │   └── repository/           # RetailRepository (network + Room fallback)
│       │   │   ├── ui/
│       │   │   │   ├── BaseActivity.java     # Applies adjustable font scaling
│       │   │   │   ├── auth/                 # LoginActivity & AuthViewModel
│       │   │   │   ├── dashboard/            # DashboardFragment & DashboardViewModel
│       │   │   │   ├── billing/              # BillingFragment, CartAdapter, BillingViewModel, BarcodeScannerActivity, InvoiceActivity, BillsHistoryActivity
│       │   │   │   ├── products/             # ProductsFragment, ProductAdapter, ProductsViewModel
│       │   │   │   ├── inventory/            # InventoryActivity (stock, stock-in, adjustments, ledger)
│       │   │   │   ├── customers/            # CustomersActivity (CRUD + invoice history)
│       │   │   │   ├── suppliers/            # SuppliersActivity (CRUD + purchase report)
│       │   │   │   ├── reports/              # ReportsFragment (MPAndroidChart + CSV/PDF export)
│       │   │   │   └── more/                 # MoreFragment & SettingsActivity
│       │   │   └── util/                     # SessionManager, CurrencyUtils, BarcodeUtils, InvoicePdfHelper, Resource
│       │   └── res/                          # XML layouts, Material 3 theme, colors, dimens, icons, navigation
│       ├── test/                             # JUnit unit tests
│       └── androidTest/                      # Instrumentation tests
├── backend/                                  # Python Flask REST API
│   ├── app/
│   │   ├── __init__.py
│   │   ├── config.py
│   │   ├── extensions.py
│   │   ├── models.py                         # SQLAlchemy models for all 14 tables
│   │   ├── routes/                           # auth, products, billing, inventory, customers, suppliers, analytics, settings
│   │   └── utils/                            # auth/JWT, barcode_gen, pdf_invoice, responses
│   ├── tests/                                # Pytest API & concurrency tests
│   ├── requirements.txt
│   ├── run.py
│   └── seed.py
├── database/
│   ├── schema.sql                            # 14-table MySQL/MariaDB schema
│   └── seed.sql                              # Initial roles, categories, products, suppliers, customers, settings
├── README.md
├── INSTALLATION.md
├── DATABASE_SETUP.md
├── API_DOCUMENTATION.md
└── PROJECT_STRUCTURE.md
```
