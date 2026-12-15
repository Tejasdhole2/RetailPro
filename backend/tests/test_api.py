import concurrent.futures
import uuid


def test_health_check(client):
    res = client.get("/api/health")
    assert res.status_code == 200
    body = res.get_json()
    assert body["success"] is True
    assert body["data"]["database"] == "connected"

    admin_ui = client.get("/admin")
    assert admin_ui.status_code == 200
    assert b"RetailPro" in admin_ui.data


def test_auth_login_and_role_permissions(client, admin_headers, staff_headers):
    bad = client.post("/api/auth/login", json={"username": "admin_test", "password": "wrong"})
    assert bad.status_code == 401

    me = client.get("/api/auth/me", headers=staff_headers)
    assert me.status_code == 200
    assert me.get_json()["data"]["role"] == "staff"

    # Staff cannot create products (admin only)
    forbidden = client.post(
        "/api/products",
        headers=staff_headers,
        json={"name": "Soap", "purchase_price": 20, "selling_price": 30, "quantity": 10},
    )
    assert forbidden.status_code == 403

    # Change password works
    cp = client.post(
        "/api/auth/change-password",
        headers=staff_headers,
        json={"current_password": "StaffPass123", "new_password": "NewStaffPass123"},
    )
    assert cp.status_code == 200
    relogin = client.post(
        "/api/auth/login", json={"username": "staff_test", "password": "NewStaffPass123"}
    )
    assert relogin.status_code == 200


def test_product_crud_auto_barcode_and_duplicate_check(client, admin_headers):
    # Create with auto-generated barcode
    res = client.post(
        "/api/products",
        headers=admin_headers,
        json={
            "name": "Organic Honey 500g",
            "purchase_price": 150,
            "selling_price": 220,
            "gst_percent": 5,
            "quantity": 15,
            "low_stock_threshold": 5,
        },
    )
    assert res.status_code == 201
    prod = res.get_json()["data"]
    assert len(prod["barcode"]) == 13

    # Lookup by barcode
    by_bc = client.get(f"/api/products/barcode/{prod['barcode']}", headers=admin_headers)
    assert by_bc.status_code == 200
    assert by_bc.get_json()["data"]["name"] == "Organic Honey 500g"

    # Duplicate barcode rejected
    dup = client.post(
        "/api/products",
        headers=admin_headers,
        json={
            "name": "Duplicate Honey",
            "barcode": prod["barcode"],
            "purchase_price": 100,
            "selling_price": 150,
            "quantity": 5,
        },
    )
    assert dup.status_code == 409

    # Update & delete (including increasing stock via add_stock and updating quantity)
    upd = client.put(
        f"/api/products/{prod['id']}",
        headers=admin_headers,
        json={"selling_price": 230, "add_stock": 10},
    )
    assert upd.status_code == 200
    assert upd.get_json()["data"]["selling_price"] == 230.0
    assert upd.get_json()["data"]["quantity"] == 25

    upd_qty = client.put(
        f"/api/products/{prod['id']}",
        headers=admin_headers,
        json={"quantity": 30},
    )
    assert upd_qty.status_code == 200
    assert upd_qty.get_json()["data"]["quantity"] == 30

    bad_qty = client.put(
        f"/api/products/{prod['id']}",
        headers=admin_headers,
        json={"add_stock": -5},
    )
    assert bad_qty.status_code == 400

    rem = client.delete(f"/api/products/{prod['id']}", headers=admin_headers)
    assert rem.status_code == 200


def test_billing_calculations_discount_gst_and_stock(client, admin_headers):
    p1 = client.post(
        "/api/products",
        headers=admin_headers,
        json={
            "name": "Rice 5kg",
            "barcode": "8901234567893",
            "purchase_price": 250,
            "selling_price": 300,
            "gst_percent": 5,
            "quantity": 10,
        },
    ).get_json()["data"]
    p2 = client.post(
        "/api/products",
        headers=admin_headers,
        json={
            "name": "Tea 250g",
            "barcode": "8901234567800",
            "purchase_price": 80,
            "selling_price": 100,
            "gst_percent": 12,
            "quantity": 8,
        },
    ).get_json()["data"]

    cust = client.post(
        "/api/customers",
        headers=admin_headers,
        json={"name": "Meera Nair", "phone": "9876543210"},
    ).get_json()["data"]

    # Case 6 & 8: Insufficient stock fails and leaves inventory unchanged
    fail_bill = client.post(
        "/api/bills",
        headers=admin_headers,
        json={
            "items": [
                {"product_id": p1["id"], "quantity": 2},
                {"product_id": p2["id"], "quantity": 50},
            ],
            "payment_method": "CASH",
        },
    )
    assert fail_bill.status_code == 409

    # Verify stock unchanged for both p1 and p2
    assert client.get(f"/api/products/{p1['id']}", headers=admin_headers).get_json()["data"]["quantity"] == 10
    assert client.get(f"/api/products/{p2['id']}", headers=admin_headers).get_json()["data"]["quantity"] == 8

    # Case 1-5, 7, 9, 10: Valid multi-item bill with 10% discount + GST + idempotency
    req_id = str(uuid.uuid4())
    # p1: 2 * 300 = 600; 10% disc = 60 -> taxable 540; 5% GST = 27.00 -> line 567.00
    # p2: 3 * 100 = 300; 10% disc = 30 -> taxable 270; 12% GST = 32.40 -> line 302.40
    # subtotal = 900.00, discount = 90.00, gst = 59.40, total = 869.40
    bill_res = client.post(
        "/api/bills",
        headers=admin_headers,
        json={
            "client_request_id": req_id,
            "customer_id": cust["id"],
            "items": [
                {"product_id": p1["id"], "quantity": 2},
                {"product_id": p2["id"], "quantity": 3},
            ],
            "discount_percent": 10,
            "payment_method": "UPI",
            "payment_reference": "UPI-REF-9988",
        },
    )
    assert bill_res.status_code == 201
    bill = bill_res.get_json()["data"]
    assert bill["subtotal"] == 900.0
    assert bill["discount_amount"] == 90.0
    assert bill["gst_amount"] == 59.4
    assert bill["total_amount"] == 869.4

    # Idempotency: repeating same client_request_id returns existing bill without deducting again
    dup_bill = client.post(
        "/api/bills",
        headers=admin_headers,
        json={
            "client_request_id": req_id,
            "items": [{"product_id": p1["id"], "quantity": 2}],
            "payment_method": "UPI",
        },
    )
    assert dup_bill.status_code == 200
    assert dup_bill.get_json()["data"]["id"] == bill["id"]

    # Stock verified deducted once
    assert client.get(f"/api/products/{p1['id']}", headers=admin_headers).get_json()["data"]["quantity"] == 8
    assert client.get(f"/api/products/{p2['id']}", headers=admin_headers).get_json()["data"]["quantity"] == 5

    # Invoice JSON & PDF endpoints work
    inv_json = client.get(f"/api/bills/{bill['id']}/invoice", headers=admin_headers)
    assert inv_json.status_code == 200
    inv_pdf = client.get(f"/api/bills/{bill['id']}/invoice?format=pdf", headers=admin_headers)
    assert inv_pdf.status_code == 200
    assert inv_pdf.data.startswith(b"%PDF")

    # Transaction history & analytics reflect real DB records
    dash = client.get("/api/analytics/dashboard", headers=admin_headers).get_json()["data"]
    assert dash["today_bills_count"] == 1
    assert dash["today_sales"] == 869.4

    profit = client.get("/api/analytics/profit", headers=admin_headers).get_json()["data"]
    # Net revenue ex GST = 810.00; COGS = 2*250 + 3*80 = 740.00; Profit = 70.00
    assert profit["total_cogs"] == 740.0
    assert profit["total_profit"] == 70.0

    csv_export = client.get("/api/analytics/export?format=csv", headers=admin_headers)
    assert csv_export.status_code == 200
    assert bill["invoice_number"] in csv_export.data.decode("utf-8")


def test_concurrent_billing_stock_safety(app, client, admin_headers):
    prod = client.post(
        "/api/products",
        headers=admin_headers,
        json={
            "name": "Limited Item",
            "purchase_price": 50,
            "selling_price": 100,
            "gst_percent": 0,
            "quantity": 5,
        },
    ).get_json()["data"]

    def attempt_buy():
        with app.test_client() as c:
            return c.post(
                "/api/bills",
                headers=admin_headers,
                json={"items": [{"product_id": prod["id"], "quantity": 3}], "payment_method": "CASH"},
            ).status_code

    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
        statuses = list(pool.map(lambda _: attempt_buy(), range(2)))

    assert sorted(statuses) == [201, 409]
    with app.app_context():
        from app.extensions import db
        db.session.remove()
    final_qty = client.get(f"/api/products/{prod['id']}", headers=admin_headers).get_json()["data"]["quantity"]
    assert final_qty == 2


def test_customers_suppliers_and_analytics_endpoints(client, admin_headers):
    sup = client.post(
        "/api/suppliers",
        headers=admin_headers,
        json={"name": "Sunrise Traders", "phone": "9811122233", "contact_person": "Vikram"},
    )
    assert sup.status_code == 201
    sup_id = sup.get_json()["data"]["id"]

    cust = client.post(
        "/api/customers",
        headers=admin_headers,
        json={"name": "Priya Verma", "phone": "9822233344", "email": "priya@example.com"},
    )
    assert cust.status_code == 201
    cust_id = cust.get_json()["data"]["id"]

    prod = client.post(
        "/api/products",
        headers=admin_headers,
        json={
            "name": "Coffee 200g",
            "supplier_id": sup_id,
            "purchase_price": 120,
            "selling_price": 160,
            "gst_percent": 5,
            "quantity": 10,
        },
    ).get_json()["data"]

    bill = client.post(
        "/api/bills",
        headers=admin_headers,
        json={
            "customer_id": cust_id,
            "items": [{"product_id": prod["id"], "quantity": 2}],
            "payment_method": "CASH",
        },
    )
    assert bill.status_code == 201

    cust_detail = client.get(f"/api/customers/{cust_id}", headers=admin_headers).get_json()["data"]
    assert len(cust_detail["invoices"]) == 1
    assert cust_detail["visit_count"] == 1

    sup_detail = client.get(f"/api/suppliers/{sup_id}", headers=admin_headers).get_json()["data"]
    assert len(sup_detail["products"]) == 1

    sales = client.get("/api/analytics/sales?period=daily", headers=admin_headers).get_json()["data"]
    assert sales["bill_count"] == 1
    prod_stats = client.get("/api/analytics/products", headers=admin_headers).get_json()["data"]
    assert prod_stats["inventory_valuation"]["total_units"] == 8


def test_inventory_stock_in_adjustment_and_settings(client, admin_headers):
    prod = client.post(
        "/api/products",
        headers=admin_headers,
        json={"name": "Milk 1L", "purchase_price": 40, "selling_price": 50, "quantity": 5},
    ).get_json()["data"]

    si = client.post(
        "/api/inventory/stock-in",
        headers=admin_headers,
        json={"product_id": prod["id"], "quantity": 10, "unit_cost": 42, "notes": "Morning delivery"},
    )
    assert si.status_code == 201

    adj_bad = client.post(
        "/api/inventory/adjustment",
        headers=admin_headers,
        json={"product_id": prod["id"], "quantity_change": -50, "reason": "Test negative"},
    )
    assert adj_bad.status_code == 400

    adj_ok = client.post(
        "/api/inventory/adjustment",
        headers=admin_headers,
        json={"product_id": prod["id"], "quantity_change": -2, "reason": "Damaged packs"},
    )
    assert adj_ok.status_code == 200
    assert adj_ok.get_json()["data"]["product"]["quantity"] == 13

    upd_set = client.put(
        "/api/settings",
        headers=admin_headers,
        json={"shop_name": "Updated Shop Name", "default_gst_percent": 12},
    )
    assert upd_set.status_code == 200
    assert upd_set.get_json()["data"]["shop_name"] == "Updated Shop Name"


def test_product_image_upload_and_empty_dashboard(client, admin_headers):
    # Empty database dashboard must succeed gracefully with zeros
    dash = client.get("/api/analytics/dashboard", headers=admin_headers)
    assert dash.status_code == 200
    assert dash.get_json()["data"]["total_products"] == 0

    # Upload base64 product image
    import base64
    sample_bytes = base64.b64encode(b"\xff\xd8\xff\xe0dummy-jpeg").decode("ascii")
    up = client.post(
        "/api/products/upload-image",
        headers=admin_headers,
        json={"image_base64": sample_bytes},
    )
    assert up.status_code == 201
    img_url = up.get_json()["data"]["image_url"]
    assert img_url.startswith("products/images/")

    # Create product referencing uploaded image
    prod = client.post(
        "/api/products",
        headers=admin_headers,
        json={
            "name": "6A Modular Switch",
            "purchase_price": 25,
            "selling_price": 45,
            "gst_percent": 18,
            "quantity": 50,
            "image_url": img_url,
        },
    )
    assert prod.status_code == 201
    assert prod.get_json()["data"]["image_url"] == img_url

    # Image requires authentication and can be served for same shop
    assert client.get(f"/api/{img_url}").status_code == 401
    served = client.get(f"/api/{img_url}", headers=admin_headers)
    assert served.status_code == 200


def test_delete_bill_restores_stock_and_qr_upload(client, admin_headers):
    import base64
    qr_b64 = base64.b64encode(b"\xff\xd8\xff\xe0dummy-qr").decode("ascii")
    qr_res = client.post("/api/settings/upload-qr", headers=admin_headers, json={"image_base64": qr_b64})
    assert qr_res.status_code == 201
    qr_url = qr_res.get_json()["data"]["payment_qr_url"]
    assert client.get(f"/api/{qr_url}", headers=admin_headers).status_code == 200

    prod = client.post(
        "/api/products",
        headers=admin_headers,
        json={"name": "16A Socket", "purchase_price": 60, "selling_price": 100, "gst_percent": 18, "quantity": 10},
    ).get_json()["data"]

    bill = client.post(
        "/api/bills",
        headers=admin_headers,
        json={"items": [{"product_id": prod["id"], "quantity": 4}], "payment_method": "ONLINE", "payment_reference": "UPI123"},
    )
    assert bill.status_code == 201
    bill_id = bill.get_json()["data"]["id"]
    assert client.get(f"/api/products/{prod['id']}", headers=admin_headers).get_json()["data"]["quantity"] == 6

    del_res = client.delete(f"/api/bills/{bill_id}", headers=admin_headers)
    assert del_res.status_code == 200
    assert client.get(f"/api/products/{prod['id']}", headers=admin_headers).get_json()["data"]["quantity"] == 10


def test_setup_admin_blocked_when_users_exist_and_works_on_fresh_db(app, client):
    # Existing test fixture already has admin_test & staff_test
    status = client.get("/api/auth/setup-status").get_json()["data"]
    assert status["needs_setup"] is False

    blocked = client.post(
        "/api/auth/setup-admin",
        json={"username": "hacker", "password": "Password123"},
    )
    assert blocked.status_code == 403

    # Clear users to simulate brand-new cloud DB
    with app.app_context():
        from app.extensions import db
        from app.models import User
        db.session.query(User).delete()
        db.session.commit()

    status2 = client.get("/api/auth/setup-status").get_json()["data"]
    assert status2["needs_setup"] is True

    created = client.post(
        "/api/auth/setup-admin",
        json={"username": "owner1", "full_name": "Shop Owner", "password": "OwnerPass123", "shop_name": "Volt Electricals"},
    )
    assert created.status_code == 201
    assert created.get_json()["data"]["user"]["role"] == "admin"
    assert created.get_json()["data"]["token"]


def test_electrical_specs_warranties_returns_expenses_and_credit_billing(client, admin_headers):
    # Create electrical product with full specifications & 24-month warranty
    p = client.post(
        "/api/products",
        headers=admin_headers,
        json={
            "name": "Havells 1200mm Ceiling Fan",
            "brand": "Havells",
            "model_number": "HV-STEALTH-48",
            "product_type": "Ceiling Fan",
            "voltage": "230V AC",
            "wattage": "52W",
            "warranty_months": 24,
            "serial_number": "SN-FAN-001",
            "purchase_price": 1800,
            "selling_price": 2500,
            "gst_percent": 18,
            "quantity": 10,
        },
    )
    assert p.status_code == 201
    prod = p.get_json()["data"]
    assert prod["brand"] == "Havells"
    assert prod["voltage"] == "230V AC"
    assert prod["warranty_months"] == 24

    cust = client.post(
        "/api/customers",
        headers=admin_headers,
        json={"name": "Ramesh Patil", "phone": "9811100011"},
    ).get_json()["data"]

    # Partial credit bill: 2 units * 2500 = 5000 + 18% GST (900) = 5900, paid 2000 -> due 3900
    bill_res = client.post(
        "/api/bills",
        headers=admin_headers,
        json={
            "customer_id": cust["id"],
            "items": [{"product_id": prod["id"], "quantity": 2, "serial_number": "SN-FAN-SALE-77"}],
            "payment_method": "UPI",
            "paid_amount": 2000,
        },
    )
    assert bill_res.status_code == 201
    bill = bill_res.get_json()["data"]
    assert bill["payment_status"] == "PARTIAL"
    assert bill["outstanding_amount"] == 3900.0
    assert bill["loyalty_points_earned"] == 20

    # Dashboard shows Today's Profit & Outstanding Payments
    dash = client.get("/api/analytics/dashboard", headers=admin_headers).get_json()["data"]
    assert dash["today_profit"] == 1400.0  # 5000 net - 3600 cost
    assert dash["outstanding_payments"] == 3900.0

    # Warranty automatically registered
    warranties = client.get("/api/warranties", headers=admin_headers).get_json()["data"]
    assert len(warranties) == 1
    assert warranties[0]["serial_number"] == "SN-FAN-SALE-77"
    assert warranties[0]["warranty_months"] == 24

    # Sales return (REFUND 1 unit restores stock from 8 -> 9 and reduces customer due)
    ret = client.post(
        "/api/returns",
        headers=admin_headers,
        json={"bill_id": bill["id"], "product_id": prod["id"], "quantity": 1, "return_type": "REFUND", "reason": "Wrong wattage"},
    )
    assert ret.status_code == 201
    assert client.get(f"/api/products/{prod['id']}", headers=admin_headers).get_json()["data"]["quantity"] == 9

    # Collect remaining payment & expense tracking
    collect = client.post(
        f"/api/bills/{bill['id']}/collect-payment",
        headers=admin_headers,
        json={"amount": 950, "payment_method": "CASH"},
    )
    assert collect.status_code == 200
    assert collect.get_json()["data"]["payment_status"] == "PAID"

    exp = client.post(
        "/api/expenses",
        headers=admin_headers,
        json={"category": "Electricity", "title": "Shop Electricity Bill", "amount": 500},
    )
    assert exp.status_code == 201
    exp_list = client.get("/api/expenses", headers=admin_headers).get_json()["data"]
    assert exp_list["total"] == 500.0

    # Audit history available
    logs = client.get("/api/settings/audit-logs", headers=admin_headers).get_json()["data"]
    assert len(logs) >= 3

    # Verify REST aliases (/api/sales, /api/stock, /api/reports/*) & strict refresh rejection of access tokens
    assert client.get("/api/sales", headers=admin_headers).status_code == 200
    assert client.get("/api/stock", headers=admin_headers).status_code == 200
    assert client.get("/api/reports/daily", headers=admin_headers).status_code == 200
    assert client.get("/api/reports/monthly", headers=admin_headers).status_code == 200
    rep_profit = client.get("/api/reports/profit", headers=admin_headers).get_json()["data"]
    assert rep_profit["total_returns_refund"] == 2950.0
    assert rep_profit["total_expenses"] == 500.0
    rep_sum = client.get("/api/reports/summary", headers=admin_headers).get_json()["data"]
    assert rep_sum["gst_summary"]["gst_collected"] == 900.0
    assert dash["total_profit"] == 1400.0
    assert dash["out_of_stock_count"] == 0

    bad_refresh = client.post("/api/auth/refresh", headers=admin_headers)
    assert bad_refresh.status_code == 401
    assert client.post("/api/auth/logout", headers=admin_headers).status_code == 200


def test_multi_shop_isolation_and_forgot_password(client, admin_headers):
    # Shop 1 creates a product
    p1 = client.post(
        "/api/products",
        headers=admin_headers,
        json={"name": "Shop1 Wire", "barcode": "8901111111112", "purchase_price": 100, "selling_price": 150, "quantity": 10},
    )
    assert p1.status_code == 201

    # Register Shop 2 cleanly
    s2 = client.post(
        "/api/auth/register-shop",
        json={
            "shop_name": "Sunrise Electricals",
            "username": "shop2_owner",
            "full_name": "Sunil Kulkarni",
            "email": "sunil@sunrise.in",
            "phone": "9890098900",
            "password": "Shop2Pass123",
        },
    )
    assert s2.status_code == 201
    shop2_headers = {"Authorization": f"Bearer {s2.get_json()['data']['token']}"}

    # Shop 2 cannot see Shop 1's product and can use the same barcode in its own shop
    shop2_prods = client.get("/api/products", headers=shop2_headers).get_json()["data"]
    assert len(shop2_prods) == 0

    p2 = client.post(
        "/api/products",
        headers=shop2_headers,
        json={"name": "Shop2 Wire", "barcode": "8901111111112", "purchase_price": 110, "selling_price": 160, "quantity": 5},
    )
    assert p2.status_code == 201

    # Forgot password works via phone verification & updates login
    fp = client.post(
        "/api/auth/forgot-password",
        json={"username": "shop2_owner", "contact": "9890098900", "new_password": "ResetPass456"},
    )
    assert fp.status_code == 200
    relogin = client.post("/api/auth/login", json={"username": "shop2_owner", "password": "ResetPass456"})
    assert relogin.status_code == 200


def test_jwt_refresh_rotation_revocation_and_sync_conflict(app, client, admin_headers):
    import datetime as dt
    import jwt as pyjwt

    # 1. Login returns both access_token and refresh_token
    login = client.post("/api/auth/login", json={"username": "admin_test", "password": "AdminPass123"})
    assert login.status_code == 200
    ldata = login.get_json()["data"]
    access_token = ldata["access_token"]
    refresh_token = ldata["refresh_token"]
    assert access_token and refresh_token

    # Refresh token cannot be used directly on protected API routes
    wrong_type = client.get("/api/auth/me", headers={"Authorization": f"Bearer {refresh_token}"})
    assert wrong_type.status_code == 401

    # Expired access token is rejected with 401
    expired_token = pyjwt.encode(
        {
            "sub": str(ldata["user"]["id"]),
            "shop_id": 1,
            "type": "access",
            "tv": 1,
            "jti": uuid.uuid4().hex,
            "exp": dt.datetime.now(dt.timezone.utc) - dt.timedelta(minutes=5),
        },
        app.config["JWT_SECRET_KEY"],
        algorithm="HS256",
    )
    exp_res = client.get("/api/auth/me", headers={"Authorization": f"Bearer {expired_token}"})
    assert exp_res.status_code == 401

    # 2. Refresh endpoint rotates refresh token and issues new access token
    ref = client.post("/api/auth/refresh", json={"refresh_token": refresh_token})
    assert ref.status_code == 200
    rdata = ref.get_json()["data"]
    new_access = rdata["access_token"]
    new_refresh = rdata["refresh_token"]
    assert new_access and new_refresh and new_refresh != refresh_token

    # Reusing the rotated old refresh token fails (401)
    reused = client.post("/api/auth/refresh", json={"refresh_token": refresh_token})
    assert reused.status_code == 401

    # 3. Logout revokes both current access and refresh tokens
    out = client.post(
        "/api/auth/logout",
        headers={"Authorization": f"Bearer {new_access}"},
        json={"refresh_token": new_refresh},
    )
    assert out.status_code == 200
    assert client.get("/api/auth/me", headers={"Authorization": f"Bearer {new_access}"}).status_code == 401
    assert client.post("/api/auth/refresh", json={"refresh_token": new_refresh}).status_code == 401

    # 4. Idempotent product creation & optimistic concurrency conflict detection
    req_id = str(uuid.uuid4())
    p1 = client.post(
        "/api/products",
        headers=admin_headers,
        json={
            "client_request_id": req_id,
            "name": "Sync Wire 2.5sqmm",
            "purchase_price": 900,
            "selling_price": 1200,
            "quantity": 10,
        },
    )
    assert p1.status_code == 201
    prod = p1.get_json()["data"]

    p1_dup = client.post(
        "/api/products",
        headers=admin_headers,
        json={
            "client_request_id": req_id,
            "name": "Sync Wire 2.5sqmm",
            "purchase_price": 900,
            "selling_price": 1200,
            "quantity": 10,
        },
    )
    assert p1_dup.status_code == 200
    assert p1_dup.get_json()["data"]["id"] == prod["id"]

    # Update with matching expected_updated_at succeeds; stale timestamp returns 409 Conflict
    upd_ok = client.put(
        f"/api/products/{prod['id']}",
        headers=admin_headers,
        json={"selling_price": 1250, "expected_updated_at": prod["updated_at"]},
    )
    assert upd_ok.status_code == 200

    upd_conflict = client.put(
        f"/api/products/{prod['id']}",
        headers=admin_headers,
        json={"selling_price": 1300, "expected_updated_at": "2020-01-01T00:00:00"},
    )
    assert upd_conflict.status_code == 409

    # 5. Customer & Supplier idempotent sync + transaction safety on partial failure
    c_req_id = str(uuid.uuid4())
    c1 = client.post(
        "/api/customers",
        headers=admin_headers,
        json={"client_request_id": c_req_id, "name": "Offline Sync Cust", "phone": "9000011111"},
    )
    assert c1.status_code == 201
    c1_dup = client.post(
        "/api/customers",
        headers=admin_headers,
        json={"client_request_id": c_req_id, "name": "Offline Sync Cust", "phone": "9000011111"},
    )
    assert c1_dup.status_code == 200
    assert c1_dup.get_json()["data"]["id"] == c1.get_json()["data"]["id"]

    # Database transaction failure / rollback safety: bill with invalid second item must not deduct first item
    qty_before = client.get(f"/api/products/{prod['id']}", headers=admin_headers).get_json()["data"]["quantity"]
    bad_tx = client.post(
        "/api/bills",
        headers=admin_headers,
        json={
            "items": [
                {"product_id": prod["id"], "quantity": 1},
                {"product_id": 999999, "quantity": 1},
            ],
            "payment_method": "CASH",
        },
    )
    assert bad_tx.status_code == 404
    qty_after = client.get(f"/api/products/{prod['id']}", headers=admin_headers).get_json()["data"]["quantity"]
    assert qty_after == qty_before


def test_cross_shop_isolation_security_hardening_and_argon2id(app, client, admin_headers, staff_headers):
    import base64
    from app.models import MediaAsset, User
    from app.extensions import db

    # 1. Verify Argon2id hashing + legacy Werkzeug scrypt transparent rehash upgrade on login
    from werkzeug.security import generate_password_hash
    with app.app_context():
        u = User.query.filter_by(username="admin_test").first()
        assert u.password_hash.startswith("$argon2id$")
        staff_u = User.query.filter_by(username="staff_test").first()
        staff_u.password_hash = generate_password_hash("StaffPass123")
        db.session.commit()
    up_login = client.post("/api/auth/login", json={"username": "staff_test", "password": "StaffPass123"})
    assert up_login.status_code == 200
    with app.app_context():
        db.session.remove()
        assert User.query.filter_by(username="staff_test").first().password_hash.startswith("$argon2id$")

    # 2. Staff blocked from admin audit logs (MED-03)
    assert client.get("/api/settings/audit-logs", headers=staff_headers).status_code == 403
    assert client.get("/api/settings/audit-logs", headers=admin_headers).status_code == 200

    # 3. Shop 1 sets receipt-visible phone/email on shop_settings; forgot-password must NOT accept shop receipt contact
    client.put(
        "/api/settings",
        headers=admin_headers,
        json={"phone": "9999911111", "email": "public_receipt@shop1.in"},
    )
    receipt_bypass = client.post(
        "/api/auth/forgot-password",
        json={"username": "admin_test", "contact": "9999911111", "new_password": "HackedPassword"},
    )
    assert receipt_bypass.status_code == 403

    # 4. Shop 1 uploads product image (stored via ObjectStorageService / MediaAsset, NOT StoredImage BLOB)
    jpg_b64 = base64.b64encode(b"\xff\xd8\xff\xe0dummy-product-img").decode("ascii")
    up = client.post("/api/products/upload-image", headers=admin_headers, json={"image_base64": jpg_b64})
    assert up.status_code == 201
    img_path = up.get_json()["data"]["image_url"]
    with app.app_context():
        assert MediaAsset.query.filter_by(shop_id=1).count() == 1

    # Reject spoofed image bytes
    bad_img = base64.b64encode(b"<html>not-an-image</html>").decode("ascii")
    assert client.post("/api/products/upload-image", headers=admin_headers, json={"image_base64": bad_img}).status_code == 400

    # Shop 1 creates product & bill with a client_request_id
    shared_req_id = str(uuid.uuid4())
    p1 = client.post(
        "/api/products",
        headers=admin_headers,
        json={"name": "Shop1 MCB", "purchase_price": 100, "selling_price": 150, "quantity": 10, "client_request_id": shared_req_id},
    ).get_json()["data"]
    b1 = client.post(
        "/api/bills",
        headers=admin_headers,
        json={"client_request_id": shared_req_id, "items": [{"product_id": p1["id"], "quantity": 1}], "payment_method": "CASH"},
    )
    assert b1.status_code == 201
    bill1 = b1.get_json()["data"]

    # Register Shop 2
    s2 = client.post(
        "/api/auth/register-shop",
        json={
            "shop_name": "Metro Wires",
            "username": "metro_owner",
            "full_name": "Metro Owner",
            "email": "metro@wires.in",
            "phone": "9800011223",
            "password": "MetroPass123",
        },
    )
    assert s2.status_code == 201
    s2_shop_id = s2.get_json()["data"]["shop"]["id"]
    s2_headers = {"Authorization": f"Bearer {s2.get_json()['data']['access_token']}"}

    # Shop 2 cannot fetch Shop 1's image
    assert client.get(f"/api/{img_path}", headers=s2_headers).status_code == 404

    # Shop 2 creates its OWN product & bill with the SAME client_request_id (CRITICAL-01 + composite unique fix)
    p2 = client.post(
        "/api/products",
        headers=s2_headers,
        json={"name": "Shop2 MCB", "purchase_price": 120, "selling_price": 180, "quantity": 8, "client_request_id": shared_req_id},
    )
    assert p2.status_code == 201
    b2 = client.post(
        "/api/bills",
        headers=s2_headers,
        json={"client_request_id": shared_req_id, "items": [{"product_id": p2.get_json()["data"]["id"], "quantity": 2}], "payment_method": "CASH"},
    )
    assert b2.status_code == 201
    assert b2.get_json()["data"]["id"] != bill1["id"]
    assert b2.get_json()["data"]["shop_id"] == s2_shop_id and s2_shop_id != 1

    # Shop 2 cannot link Shop 1's bill_id in warranty creation (HIGH-01)
    cross_w = client.post(
        "/api/warranties",
        headers=s2_headers,
        json={"product_id": p2.get_json()["data"]["id"], "bill_id": bill1["id"], "warranty_months": 12},
    )
    assert cross_w.status_code == 404

    # Validation checks return 400 (not 500)
    assert client.get("/api/bills?start_date=not-a-date", headers=admin_headers).status_code == 400
    assert client.post("/api/products", headers=admin_headers, json={"name": "Bad", "quantity": "abc"}).status_code == 400

    # Rate limit check on /api/auth/login (after 10 rapid hits -> 429)
    from app.utils.rate_limit import reset_rate_limits
    reset_rate_limits()
    statuses = []
    for _ in range(11):
        r = client.post("/api/auth/login", json={"username": "admin_test", "password": "wrong"})
        statuses.append(r.status_code)
    assert 429 in statuses


def test_reports_backup_restore_logo_and_user_management(client, admin_headers):
    import base64

    # Create product & bill so reports and dashboard series have real data
    p = client.post(
        "/api/products",
        headers=admin_headers,
        json={"name": "Anchor Modular 16A Socket", "purchase_price": 60, "selling_price": 100, "gst_percent": 18, "quantity": 20},
    ).get_json()["data"]
    b = client.post(
        "/api/bills",
        headers=admin_headers,
        json={"items": [{"product_id": p["id"], "quantity": 2}], "payment_method": "UPI"},
    )
    assert b.status_code == 201

    # Dashboard series bill_count > 0
    dash = client.get("/api/analytics/dashboard", headers=admin_headers).get_json()["data"]
    assert dash["weekly_series"][-1]["bill_count"] >= 1
    assert dash["monthly_series"][-1]["bill_count"] >= 1

    # Reports endpoints & PDF export
    for ep in ("/api/reports/daily", "/api/reports/monthly", "/api/reports/profit", "/api/reports/summary"):
        r = client.get(ep, headers=admin_headers)
        assert r.status_code == 200
        assert r.get_json()["success"] is True

    pdf_exp = client.get("/api/analytics/export?format=pdf", headers=admin_headers)
    assert pdf_exp.status_code == 200
    assert pdf_exp.data.startswith(b"%PDF")

    # Shop logo upload & serving
    png_b64 = base64.b64encode(b"\x89PNG\r\n\x1a\ndummy-logo").decode("ascii")
    logo_res = client.post("/api/settings/upload-logo", headers=admin_headers, json={"image_base64": png_b64})
    assert logo_res.status_code == 201
    logo_url = logo_res.get_json()["data"]["logo_url"]
    assert client.get(f"/api/{logo_url}", headers=admin_headers).status_code == 200

    # Backup & restore
    bk = client.get("/api/settings/backup", headers=admin_headers)
    assert bk.status_code == 200
    bk_data = bk.get_json()["data"]
    assert len(bk_data["products"]) >= 1
    rst = client.post(
        "/api/settings/restore",
        headers=admin_headers,
        json={"shop_settings": {"tagline": "Restored Tagline"}, "categories": [{"name": "Switchboards"}]},
    )
    assert rst.status_code == 200
    assert rst.get_json()["data"]["settings_updated"] is True
    assert rst.get_json()["data"]["categories"] == 1

    # Staff creation & user management
    reg = client.post(
        "/api/auth/register",
        headers=admin_headers,
        json={"username": "cashier2", "full_name": "Cashier Two", "password": "CashierPass123", "role": "staff"},
    )
    assert reg.status_code == 201
    uid = reg.get_json()["data"]["id"]
    users_list = client.get("/api/users", headers=admin_headers)
    assert users_list.status_code == 200
    assert any(u["username"] == "cashier2" for u in users_list.get_json()["data"])
    upd_u = client.put(f"/api/users/{uid}", headers=admin_headers, json={"full_name": "Cashier Updated", "is_active": False})
    assert upd_u.status_code == 200
    assert upd_u.get_json()["data"]["is_active"] is False





