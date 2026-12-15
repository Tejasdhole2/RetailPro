import os
from datetime import datetime, timezone
from flask import Flask, send_from_directory
from sqlalchemy import inspect, text
from werkzeug.middleware.proxy_fix import ProxyFix

from .config import Config
from .extensions import cors, db
from .routes.analytics import analytics_bp, reports_bp
from .routes.auth import auth_bp, users_bp
from .routes.billing import billing_bp
from .routes.customers import customers_bp
from .routes.electrical import expenses_bp, returns_bp, warranties_bp
from .routes.inventory import inventory_bp
from .routes.products import categories_bp, products_bp
from .routes.settings import health_bp, settings_bp
from .routes.suppliers import suppliers_bp
from .utils.responses import error_response


def create_app(config_class=Config):
    app = Flask(__name__)
    app.config.from_object(config_class)

    if app.config.get("TRUST_PROXY_HEADERS", False):
        app.wsgi_app = ProxyFix(app.wsgi_app, x_for=1, x_proto=1, x_host=1, x_prefix=1)

    db.init_app(app)
    raw_origins = app.config.get("CORS_ORIGINS", "*")
    origins = [o.strip() for o in raw_origins.split(",") if o.strip()] if raw_origins != "*" else "*"
    cors.init_app(app, resources={r"/api/*": {"origins": origins}})

    app.register_blueprint(health_bp, url_prefix="/api")
    app.register_blueprint(auth_bp, url_prefix="/api/auth")
    app.register_blueprint(users_bp, url_prefix="/api/users")
    app.register_blueprint(products_bp, url_prefix="/api/products")
    app.register_blueprint(categories_bp, url_prefix="/api/categories")
    app.register_blueprint(billing_bp, url_prefix="/api/bills")
    app.register_blueprint(billing_bp, url_prefix="/api/sales", name="sales_alias")
    app.register_blueprint(inventory_bp, url_prefix="/api/inventory")
    app.register_blueprint(inventory_bp, url_prefix="/api/stock", name="stock_alias")
    app.register_blueprint(customers_bp, url_prefix="/api/customers")
    app.register_blueprint(suppliers_bp, url_prefix="/api/suppliers")
    app.register_blueprint(analytics_bp, url_prefix="/api/analytics")
    app.register_blueprint(reports_bp, url_prefix="/api/reports")
    app.register_blueprint(settings_bp, url_prefix="/api/settings")
    app.register_blueprint(warranties_bp, url_prefix="/api/warranties")
    app.register_blueprint(expenses_bp, url_prefix="/api/expenses")
    app.register_blueprint(returns_bp, url_prefix="/api/returns")

    web_admin_dir = os.path.abspath(os.path.join(app.root_path, "..", "..", "web-admin"))

    @app.get("/admin")
    @app.get("/admin/")
    def web_admin_index():
        return send_from_directory(web_admin_dir, "index.html")

    @app.get("/admin/<path:asset>")
    def web_admin_assets(asset):
        return send_from_directory(web_admin_dir, asset)

    @app.errorhandler(404)
    def not_found(_e):
        return error_response("Endpoint not found", 404)

    @app.errorhandler(405)
    def method_not_allowed(_e):
        return error_response("Method not allowed", 405)

    @app.errorhandler(413)
    def request_too_large(_e):
        return error_response("Request payload exceeds maximum allowed size", 413)

    @app.errorhandler(500)
    def internal_error(_e):
        db.session.rollback()
        return error_response("Internal server error", 500)

    if app.config.get("AUTO_INIT_DB", False):
        _ensure_schema_and_defaults(app)

    return app


def seed_default_categories_for_shop(shop_id: int):
    from .models import Category

    if Category.query.filter_by(shop_id=shop_id).count() == 0:
        for name, desc in [
            ("Wires & Cables", "FR/FRLS copper wires, armored & flexible cables"),
            ("Switches & Sockets", "Modular switches, 6A/16A sockets, regulator plates"),
            ("LED Lights & Fans", "LED bulbs, tube lights, panels, ceiling & exhaust fans"),
            ("MCB & Switchgear", "MCBs, RCCBs, isolators, distribution boards"),
            ("Conduits & Fittings", "PVC pipes, junction boxes, bends, saddles, tapes"),
            ("Tools & Inverters", "Testers, multimeters, stabilizers, batteries"),
        ]:
            db.session.add(Category(shop_id=shop_id, name=name, description=desc))


def seed_shop_defaults(shop):
    from .models import Role, ShopSettings

    if not Role.query.filter_by(name="admin").first():
        db.session.add(Role(name="admin", description="Store Owner / Administrator"))
    if not Role.query.filter_by(name="staff").first():
        db.session.add(Role(name="staff", description="Cashier / Billing Staff"))
    db.session.flush()

    if not ShopSettings.query.filter_by(shop_id=shop.id).first():
        db.session.add(
            ShopSettings(
                shop_id=shop.id,
                shop_name=shop.name,
                tagline=shop.tagline or "Switches, Wiring, Lighting & Electrical Supplies",
                default_gst_percent=18.00,
                invoice_prefix="ELE",
                currency_symbol="₹",
                currency_code="INR",
                receipt_footer=f"Thank you for shopping at {shop.name}!",
                printer_width_mm=58,
            )
        )
    seed_default_categories_for_shop(shop.id)


def _migrate_existing_columns():
    """Safely add columns and per-shop unique/composite indexes to pre-existing databases."""
    inspector = inspect(db.engine)
    existing_tables = set(inspector.get_table_names())
    alterations = {
        "users": [
            ("shop_id", "INT NOT NULL DEFAULT 1"),
            ("permissions", "VARCHAR(500) NULL"),
            ("token_version", "INT NOT NULL DEFAULT 1"),
        ],
        "categories": [("shop_id", "INT NOT NULL DEFAULT 1")],
        "suppliers": [
            ("shop_id", "INT NOT NULL DEFAULT 1"),
            ("outstanding_balance", "DECIMAL(14,2) NOT NULL DEFAULT 0.00"),
            ("client_request_id", "VARCHAR(64) NULL"),
        ],
        "products": [
            ("shop_id", "INT NOT NULL DEFAULT 1"),
            ("brand", "VARCHAR(100) NULL"),
            ("model_number", "VARCHAR(100) NULL"),
            ("product_type", "VARCHAR(100) NULL"),
            ("description", "TEXT NULL"),
            ("voltage", "VARCHAR(50) NULL"),
            ("wattage", "VARCHAR(50) NULL"),
            ("warranty_months", "INT NOT NULL DEFAULT 0"),
            ("serial_number", "VARCHAR(120) NULL"),
            ("client_request_id", "VARCHAR(64) NULL"),
        ],
        "customers": [
            ("shop_id", "INT NOT NULL DEFAULT 1"),
            ("outstanding_balance", "DECIMAL(14,2) NOT NULL DEFAULT 0.00"),
            ("loyalty_points", "INT NOT NULL DEFAULT 0"),
            ("client_request_id", "VARCHAR(64) NULL"),
        ],
        "purchases": [
            ("shop_id", "INT NOT NULL DEFAULT 1"),
            ("paid_amount", "DECIMAL(14,2) NOT NULL DEFAULT 0.00"),
            ("payment_status", "VARCHAR(20) NOT NULL DEFAULT 'PAID'"),
        ],
        "bills": [
            ("shop_id", "INT NOT NULL DEFAULT 1"),
            ("client_request_id", "VARCHAR(64) NULL"),
            ("paid_amount", "DECIMAL(14,2) NOT NULL DEFAULT 0.00"),
            ("outstanding_amount", "DECIMAL(14,2) NOT NULL DEFAULT 0.00"),
            ("loyalty_points_earned", "INT NOT NULL DEFAULT 0"),
        ],
        "bill_items": [
            ("serial_number", "VARCHAR(120) NULL"),
            ("warranty_months", "INT NOT NULL DEFAULT 0"),
        ],
        "inventory_transactions": [("shop_id", "INT NOT NULL DEFAULT 1")],
        "shop_settings": [
            ("shop_id", "INT NOT NULL DEFAULT 1"),
            ("logo_url", "VARCHAR(500) NULL"),
            ("printer_width_mm", "INT NOT NULL DEFAULT 58"),
            ("printer_name", "VARCHAR(120) NULL"),
        ],
        "audit_logs": [("shop_id", "INT NOT NULL DEFAULT 1")],
        "stored_images": [("shop_id", "INT NOT NULL DEFAULT 1")],
    }
    for table, cols in alterations.items():
        if table not in existing_tables:
            continue
        existing_cols = {c["name"] for c in inspector.get_columns(table)}
        for col_name, col_def in cols:
            if col_name not in existing_cols:
                db.session.execute(text(f"ALTER TABLE {table} ADD COLUMN {col_name} {col_def}"))

    # Replace legacy global UNIQUE(client_request_id) with composite UNIQUE(shop_id, client_request_id)
    composite_targets = {
        "suppliers": "uq_suppliers_shop_req",
        "products": "uq_products_shop_req",
        "customers": "uq_customers_shop_req",
        "bills": "uq_bills_shop_req",
    }
    for table, target_uq in composite_targets.items():
        if table not in existing_tables:
            continue
        uniques = inspector.get_unique_constraints(table)
        indexes = inspector.get_indexes(table)
        has_composite = any(u.get("column_names") == ["shop_id", "client_request_id"] for u in uniques) or any(
            i.get("unique") and i.get("column_names") == ["shop_id", "client_request_id"] for i in indexes
        )
        for idx in indexes:
            if idx.get("unique") and idx.get("column_names") == ["client_request_id"] and idx.get("name"):
                db.session.execute(text(f"ALTER TABLE {table} DROP INDEX `{idx['name']}`"))
        if not has_composite:
            db.session.execute(text(f"ALTER TABLE {table} ADD UNIQUE KEY {target_uq} (shop_id, client_request_id)"))

    # Ensure composite performance indexes exist
    perf_indexes = [
        ("products", "idx_products_shop_active_name", "(shop_id, is_active, name)"),
        ("bills", "idx_bills_shop_billed_at", "(shop_id, billed_at)"),
    ]
    for table, idx_name, cols_sql in perf_indexes:
        if table not in existing_tables:
            continue
        existing_idx_names = {i.get("name") for i in inspector.get_indexes(table)}
        if idx_name not in existing_idx_names:
            db.session.execute(text(f"ALTER TABLE {table} ADD INDEX {idx_name} {cols_sql}"))


def _purge_expired_revoked_tokens():
    from .models import RevokedToken

    now = datetime.now(timezone.utc).replace(tzinfo=None)
    RevokedToken.query.filter(RevokedToken.expires_at < now).delete(synchronize_session=False)


def _ensure_local_database_exists(app):
    """If running against local MySQL/MariaDB, ensure the target database exists before create_all."""
    uri = app.config.get("SQLALCHEMY_DATABASE_URI", "")
    if not uri.startswith("mysql+pymysql://"):
        return
    try:
        from sqlalchemy.engine import make_url
        import pymysql

        parsed = make_url(uri)
        if parsed.host in ("127.0.0.1", "localhost") and parsed.database:
            conn = pymysql.connect(
                host=parsed.host,
                port=parsed.port or 3306,
                user=parsed.username or "root",
                password=parsed.password or "",
            )
            with conn.cursor() as cur:
                cur.execute(
                    f"CREATE DATABASE IF NOT EXISTS `{parsed.database}` "
                    "CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci"
                )
            conn.commit()
            conn.close()
    except Exception as ex:
        app.logger.warning("Could not pre-create local database: %s", ex)


def _ensure_schema_and_defaults(app):
    from .models import Shop

    _ensure_local_database_exists(app)
    with app.app_context():
        try:
            db.create_all()
            _migrate_existing_columns()
            _purge_expired_revoked_tokens()
            default_shop = Shop.query.filter_by(id=1).first()
            if not default_shop:
                default_shop = Shop(
                    id=1,
                    name="RetailPro Electricals",
                    tagline="Switches, Wiring, Lighting & Electrical Supplies",
                )
                db.session.add(default_shop)
                db.session.flush()

            seed_shop_defaults(default_shop)
            db.session.commit()
        except Exception:
            app.logger.exception("Database auto-initialization failed")
            db.session.rollback()
