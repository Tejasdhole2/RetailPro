import os
import shutil
import sys
import tempfile
import pytest
from sqlalchemy import text

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))

from app import create_app
from app.config import TestConfig
from app.extensions import db
from app.models import Category, Role, Shop, ShopSettings, Supplier, User
from app.utils.passwords import hash_password
from app.utils.rate_limit import reset_rate_limits


@pytest.fixture(scope="session")
def app():
    import pymysql

    conn = pymysql.connect(host="127.0.0.1", user="root", password="")
    with conn.cursor() as cur:
        cur.execute("CREATE DATABASE IF NOT EXISTS retailpro_test_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci")
    conn.commit()
    conn.close()

    temp_storage_dir = tempfile.mkdtemp(prefix="retailpro_obj_")
    TestConfig.OBJECT_STORAGE_DIR = temp_storage_dir
    test_app = create_app(TestConfig)
    with test_app.app_context():
        db.drop_all()
        db.create_all()
        db.session.remove()
    yield test_app
    with test_app.app_context():
        db.session.remove()
        db.engine.dispose()
        db.drop_all()
    shutil.rmtree(temp_storage_dir, ignore_errors=True)


@pytest.fixture(autouse=True)
def clean_db(app):
    reset_rate_limits()
    with app.app_context():
        db.session.execute(text("SET FOREIGN_KEY_CHECKS = 0"))
        for table in reversed(db.metadata.sorted_tables):
            db.session.execute(table.delete())
        db.session.execute(text("SET FOREIGN_KEY_CHECKS = 1"))
        db.session.commit()

        shop = Shop(id=1, name="RetailPro Test Shop", tagline="Electrical Test Store")
        admin_role = Role(name="admin", description="Admin")
        staff_role = Role(name="staff", description="Staff")
        db.session.add_all([shop, admin_role, staff_role])
        db.session.flush()

        admin = User(
            role_id=admin_role.id,
            username="admin_test",
            full_name="Test Admin",
            email="admin@test.local",
            password_hash=hash_password("AdminPass123"),
            is_active=True,
        )
        staff = User(
            role_id=staff_role.id,
            username="staff_test",
            full_name="Test Staff",
            email="staff@test.local",
            password_hash=hash_password("StaffPass123"),
            is_active=True,
        )
        cat = Category(name="Groceries", description="Staples")
        sup = Supplier(name="Test Supplier", phone="9999988888", contact_person="Mr. Rao")
        settings = ShopSettings(shop_name="RetailPro Test Shop", invoice_prefix="TST", default_gst_percent=5.0)
        db.session.add_all([admin, staff, cat, sup, settings])
        db.session.commit()
        db.session.remove()
    yield
    with app.app_context():
        db.session.remove()


@pytest.fixture
def client(app):
    return app.test_client()


@pytest.fixture
def admin_headers(client):
    res = client.post("/api/auth/login", json={"username": "admin_test", "password": "AdminPass123"})
    token = res.get_json()["data"]["token"]
    return {"Authorization": f"Bearer {token}"}


@pytest.fixture
def staff_headers(client):
    res = client.post("/api/auth/login", json={"username": "staff_test", "password": "StaffPass123"})
    token = res.get_json()["data"]["token"]
    return {"Authorization": f"Bearer {token}"}
