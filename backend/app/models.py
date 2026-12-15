from datetime import datetime, timezone
from decimal import Decimal
from .extensions import db


def utcnow():
    return datetime.now(timezone.utc).replace(tzinfo=None)


def dec_to_float(val):
    if val is None:
        return 0.0
    if isinstance(val, Decimal):
        return float(round(val, 2))
    return float(round(val, 2))


class TimestampMixin:
    created_at = db.Column(db.DateTime, nullable=False, default=utcnow)
    updated_at = db.Column(db.DateTime, nullable=False, default=utcnow, onupdate=utcnow)


class Shop(TimestampMixin, db.Model):
    __tablename__ = "shops"

    id = db.Column(db.Integer, primary_key=True)
    name = db.Column(db.String(150), nullable=False, index=True)
    tagline = db.Column(db.String(200), nullable=True)
    owner_name = db.Column(db.String(120), nullable=True)
    phone = db.Column(db.String(30), nullable=True)
    email = db.Column(db.String(150), nullable=True)
    address = db.Column(db.Text, nullable=True)
    gstin = db.Column(db.String(20), nullable=True)
    is_active = db.Column(db.Boolean, nullable=False, default=True)

    def to_dict(self):
        return {
            "id": self.id,
            "name": self.name,
            "tagline": self.tagline,
            "owner_name": self.owner_name,
            "phone": self.phone,
            "email": self.email,
            "address": self.address,
            "gstin": self.gstin,
            "is_active": bool(self.is_active),
            "created_at": self.created_at.isoformat() if self.created_at else None,
        }


class Role(TimestampMixin, db.Model):
    __tablename__ = "roles"

    id = db.Column(db.Integer, primary_key=True)
    name = db.Column(db.String(50), nullable=False, unique=True)
    description = db.Column(db.String(255), nullable=True)

    users = db.relationship("User", back_populates="role", lazy="dynamic")

    def to_dict(self):
        return {
            "id": self.id,
            "name": self.name,
            "description": self.description,
        }


class User(TimestampMixin, db.Model):
    __tablename__ = "users"

    id = db.Column(db.Integer, primary_key=True)
    shop_id = db.Column(db.Integer, db.ForeignKey("shops.id"), nullable=False, default=1, index=True)
    role_id = db.Column(db.Integer, db.ForeignKey("roles.id"), nullable=False, index=True)
    username = db.Column(db.String(64), nullable=False, unique=True)
    full_name = db.Column(db.String(120), nullable=False)
    email = db.Column(db.String(150), nullable=True, unique=True)
    phone = db.Column(db.String(20), nullable=True)
    password_hash = db.Column(db.String(255), nullable=False)
    permissions = db.Column(db.String(500), nullable=True)
    token_version = db.Column(db.Integer, nullable=False, default=1)
    is_active = db.Column(db.Boolean, nullable=False, default=True, index=True)

    role = db.relationship("Role", back_populates="users")
    shop = db.relationship("Shop")

    def permission_list(self):
        if self.role and self.role.name == "admin":
            return [
                "billing", "products", "inventory", "customers",
                "suppliers", "reports", "warranties", "expenses", "returns", "settings"
            ]
        if not self.permissions:
            return ["billing", "customers", "warranties", "returns"]
        return [p.strip() for p in self.permissions.split(",") if p.strip()]

    def to_dict(self):
        return {
            "id": self.id,
            "shop_id": self.shop_id,
            "shop_name": self.shop.name if self.shop else "RetailPro Electricals",
            "role_id": self.role_id,
            "role": self.role.name if self.role else "staff",
            "username": self.username,
            "full_name": self.full_name,
            "email": self.email,
            "phone": self.phone,
            "permissions": self.permission_list(),
            "is_active": bool(self.is_active),
            "created_at": self.created_at.isoformat() if self.created_at else None,
        }


class Category(TimestampMixin, db.Model):
    __tablename__ = "categories"
    __table_args__ = (db.UniqueConstraint("shop_id", "name", name="uq_categories_shop_name"),)

    id = db.Column(db.Integer, primary_key=True)
    shop_id = db.Column(db.Integer, db.ForeignKey("shops.id"), nullable=False, default=1, index=True)
    name = db.Column(db.String(100), nullable=False)
    description = db.Column(db.String(255), nullable=True)

    products = db.relationship("Product", back_populates="category", lazy="dynamic")

    def to_dict(self):
        return {
            "id": self.id,
            "shop_id": self.shop_id,
            "name": self.name,
            "description": self.description,
        }


class Supplier(TimestampMixin, db.Model):
    __tablename__ = "suppliers"
    __table_args__ = (
        db.UniqueConstraint("shop_id", "client_request_id", name="uq_suppliers_shop_req"),
    )

    id = db.Column(db.Integer, primary_key=True)
    shop_id = db.Column(db.Integer, db.ForeignKey("shops.id"), nullable=False, default=1, index=True)
    name = db.Column(db.String(150), nullable=False, index=True)
    contact_person = db.Column(db.String(120), nullable=True)
    phone = db.Column(db.String(20), nullable=False, index=True)
    email = db.Column(db.String(150), nullable=True)
    address = db.Column(db.Text, nullable=True)
    gstin = db.Column(db.String(20), nullable=True)
    outstanding_balance = db.Column(db.Numeric(14, 2), nullable=False, default=0.00)
    client_request_id = db.Column(db.String(64), nullable=True)
    is_active = db.Column(db.Boolean, nullable=False, default=True)

    products = db.relationship("Product", back_populates="supplier", lazy="dynamic")
    purchases = db.relationship("Purchase", back_populates="supplier", lazy="dynamic")

    def to_dict(self):
        return {
            "id": self.id,
            "shop_id": self.shop_id,
            "name": self.name,
            "contact_person": self.contact_person,
            "phone": self.phone,
            "email": self.email,
            "address": self.address,
            "gstin": self.gstin,
            "outstanding_balance": dec_to_float(self.outstanding_balance),
            "is_active": bool(self.is_active),
            "created_at": self.created_at.isoformat() if self.created_at else None,
            "updated_at": self.updated_at.isoformat() if self.updated_at else None,
        }


class Product(TimestampMixin, db.Model):
    __tablename__ = "products"
    __table_args__ = (
        db.UniqueConstraint("shop_id", "sku", name="uq_products_shop_sku"),
        db.UniqueConstraint("shop_id", "barcode", name="uq_products_shop_barcode"),
        db.UniqueConstraint("shop_id", "client_request_id", name="uq_products_shop_req"),
        db.Index("idx_products_shop_active_name", "shop_id", "is_active", "name"),
    )

    id = db.Column(db.Integer, primary_key=True)
    shop_id = db.Column(db.Integer, db.ForeignKey("shops.id"), nullable=False, default=1, index=True)
    sku = db.Column(db.String(50), nullable=False)
    barcode = db.Column(db.String(64), nullable=False, index=True)
    name = db.Column(db.String(180), nullable=False, index=True)
    brand = db.Column(db.String(100), nullable=True, index=True)
    model_number = db.Column(db.String(100), nullable=True)
    product_type = db.Column(db.String(100), nullable=True)
    description = db.Column(db.Text, nullable=True)
    voltage = db.Column(db.String(50), nullable=True)
    wattage = db.Column(db.String(50), nullable=True)
    warranty_months = db.Column(db.Integer, nullable=False, default=0)
    serial_number = db.Column(db.String(120), nullable=True)
    category_id = db.Column(db.Integer, db.ForeignKey("categories.id"), nullable=True, index=True)
    supplier_id = db.Column(db.Integer, db.ForeignKey("suppliers.id"), nullable=True, index=True)
    purchase_price = db.Column(db.Numeric(12, 2), nullable=False, default=0.00)
    selling_price = db.Column(db.Numeric(12, 2), nullable=False, default=0.00)
    gst_percent = db.Column(db.Numeric(5, 2), nullable=False, default=0.00)
    quantity = db.Column(db.Integer, nullable=False, default=0)
    low_stock_threshold = db.Column(db.Integer, nullable=False, default=5)
    unit = db.Column(db.String(30), nullable=False, default="pcs")
    image_url = db.Column(db.String(500), nullable=True)
    client_request_id = db.Column(db.String(64), nullable=True)
    is_active = db.Column(db.Boolean, nullable=False, default=True)

    category = db.relationship("Category", back_populates="products")
    supplier = db.relationship("Supplier", back_populates="products")

    def stock_status(self):
        if self.quantity <= 0:
            return "OUT_OF_STOCK"
        if self.quantity <= self.low_stock_threshold:
            return "LOW_STOCK"
        return "IN_STOCK"

    def to_dict(self):
        return {
            "id": self.id,
            "shop_id": self.shop_id,
            "sku": self.sku,
            "barcode": self.barcode,
            "name": self.name,
            "brand": self.brand,
            "model_number": self.model_number,
            "product_type": self.product_type,
            "description": self.description,
            "voltage": self.voltage,
            "wattage": self.wattage,
            "warranty_months": int(self.warranty_months or 0),
            "serial_number": self.serial_number,
            "category_id": self.category_id,
            "category_name": self.category.name if self.category else None,
            "supplier_id": self.supplier_id,
            "supplier_name": self.supplier.name if self.supplier else None,
            "purchase_price": dec_to_float(self.purchase_price),
            "selling_price": dec_to_float(self.selling_price),
            "gst_percent": dec_to_float(self.gst_percent),
            "quantity": self.quantity,
            "low_stock_threshold": self.low_stock_threshold,
            "unit": self.unit,
            "image_url": self.image_url,
            "stock_status": self.stock_status(),
            "is_active": bool(self.is_active),
            "created_at": self.created_at.isoformat() if self.created_at else None,
            "updated_at": self.updated_at.isoformat() if self.updated_at else None,
        }


class Customer(TimestampMixin, db.Model):
    __tablename__ = "customers"
    __table_args__ = (
        db.UniqueConstraint("shop_id", "phone", name="uq_customers_shop_phone"),
        db.UniqueConstraint("shop_id", "client_request_id", name="uq_customers_shop_req"),
    )

    id = db.Column(db.Integer, primary_key=True)
    shop_id = db.Column(db.Integer, db.ForeignKey("shops.id"), nullable=False, default=1, index=True)
    name = db.Column(db.String(150), nullable=False, index=True)
    phone = db.Column(db.String(20), nullable=False, index=True)
    email = db.Column(db.String(150), nullable=True)
    address = db.Column(db.Text, nullable=True)
    total_purchases = db.Column(db.Numeric(14, 2), nullable=False, default=0.00)
    outstanding_balance = db.Column(db.Numeric(14, 2), nullable=False, default=0.00)
    loyalty_points = db.Column(db.Integer, nullable=False, default=0)
    visit_count = db.Column(db.Integer, nullable=False, default=0)
    client_request_id = db.Column(db.String(64), nullable=True)
    is_active = db.Column(db.Boolean, nullable=False, default=True)

    bills = db.relationship("Bill", back_populates="customer", lazy="dynamic")

    def to_dict(self):
        return {
            "id": self.id,
            "shop_id": self.shop_id,
            "name": self.name,
            "phone": self.phone,
            "email": self.email,
            "address": self.address,
            "total_purchases": dec_to_float(self.total_purchases),
            "outstanding_balance": dec_to_float(self.outstanding_balance),
            "loyalty_points": int(self.loyalty_points or 0),
            "visit_count": self.visit_count,
            "is_active": bool(self.is_active),
            "created_at": self.created_at.isoformat() if self.created_at else None,
            "updated_at": self.updated_at.isoformat() if self.updated_at else None,
        }


class Purchase(TimestampMixin, db.Model):
    __tablename__ = "purchases"
    __table_args__ = (db.UniqueConstraint("shop_id", "purchase_number", name="uq_purchases_shop_num"),)

    id = db.Column(db.Integer, primary_key=True)
    shop_id = db.Column(db.Integer, db.ForeignKey("shops.id"), nullable=False, default=1, index=True)
    purchase_number = db.Column(db.String(50), nullable=False)
    supplier_id = db.Column(db.Integer, db.ForeignKey("suppliers.id"), nullable=True, index=True)
    user_id = db.Column(db.Integer, db.ForeignKey("users.id"), nullable=False)
    total_amount = db.Column(db.Numeric(14, 2), nullable=False, default=0.00)
    paid_amount = db.Column(db.Numeric(14, 2), nullable=False, default=0.00)
    payment_status = db.Column(db.String(20), nullable=False, default="PAID")
    notes = db.Column(db.Text, nullable=True)
    purchase_date = db.Column(db.DateTime, nullable=False, default=utcnow, index=True)

    supplier = db.relationship("Supplier", back_populates="purchases")
    user = db.relationship("User")
    items = db.relationship("PurchaseItem", back_populates="purchase", cascade="all, delete-orphan")

    def to_dict(self, include_items=False):
        data = {
            "id": self.id,
            "shop_id": self.shop_id,
            "purchase_number": self.purchase_number,
            "supplier_id": self.supplier_id,
            "supplier_name": self.supplier.name if self.supplier else None,
            "user_id": self.user_id,
            "user_name": self.user.full_name if self.user else None,
            "total_amount": dec_to_float(self.total_amount),
            "paid_amount": dec_to_float(self.paid_amount),
            "payment_status": self.payment_status,
            "notes": self.notes,
            "purchase_date": self.purchase_date.isoformat() if self.purchase_date else None,
        }
        if include_items:
            data["items"] = [item.to_dict() for item in self.items]
        return data


class PurchaseItem(TimestampMixin, db.Model):
    __tablename__ = "purchase_items"

    id = db.Column(db.Integer, primary_key=True)
    purchase_id = db.Column(db.Integer, db.ForeignKey("purchases.id"), nullable=False, index=True)
    product_id = db.Column(db.Integer, db.ForeignKey("products.id"), nullable=False, index=True)
    quantity = db.Column(db.Integer, nullable=False)
    unit_cost = db.Column(db.Numeric(12, 2), nullable=False)
    total_cost = db.Column(db.Numeric(14, 2), nullable=False)

    purchase = db.relationship("Purchase", back_populates="items")
    product = db.relationship("Product")

    def to_dict(self):
        return {
            "id": self.id,
            "purchase_id": self.purchase_id,
            "product_id": self.product_id,
            "product_name": self.product.name if self.product else None,
            "quantity": self.quantity,
            "unit_cost": dec_to_float(self.unit_cost),
            "total_cost": dec_to_float(self.total_cost),
        }


class Bill(TimestampMixin, db.Model):
    __tablename__ = "bills"
    __table_args__ = (
        db.UniqueConstraint("shop_id", "invoice_number", name="uq_bills_shop_invoice"),
        db.UniqueConstraint("shop_id", "client_request_id", name="uq_bills_shop_req"),
        db.Index("idx_bills_shop_billed_at", "shop_id", "billed_at"),
    )

    id = db.Column(db.Integer, primary_key=True)
    shop_id = db.Column(db.Integer, db.ForeignKey("shops.id"), nullable=False, default=1, index=True)
    invoice_number = db.Column(db.String(50), nullable=False, index=True)
    client_request_id = db.Column(db.String(64), nullable=True)
    customer_id = db.Column(db.Integer, db.ForeignKey("customers.id"), nullable=True, index=True)
    user_id = db.Column(db.Integer, db.ForeignKey("users.id"), nullable=False, index=True)
    subtotal = db.Column(db.Numeric(14, 2), nullable=False, default=0.00)
    discount_percent = db.Column(db.Numeric(5, 2), nullable=False, default=0.00)
    discount_amount = db.Column(db.Numeric(12, 2), nullable=False, default=0.00)
    gst_amount = db.Column(db.Numeric(12, 2), nullable=False, default=0.00)
    total_amount = db.Column(db.Numeric(14, 2), nullable=False, default=0.00)
    paid_amount = db.Column(db.Numeric(14, 2), nullable=False, default=0.00)
    outstanding_amount = db.Column(db.Numeric(14, 2), nullable=False, default=0.00)
    loyalty_points_earned = db.Column(db.Integer, nullable=False, default=0)
    payment_status = db.Column(db.String(20), nullable=False, default="PAID")
    notes = db.Column(db.Text, nullable=True)
    billed_at = db.Column(db.DateTime, nullable=False, default=utcnow, index=True)

    customer = db.relationship("Customer", back_populates="bills")
    user = db.relationship("User")
    items = db.relationship("BillItem", back_populates="bill", cascade="all, delete-orphan")
    payments = db.relationship("Payment", back_populates="bill", cascade="all, delete-orphan")

    def to_dict(self, include_items=False):
        primary_payment = self.payments[0] if self.payments else None
        data = {
            "id": self.id,
            "shop_id": self.shop_id,
            "invoice_number": self.invoice_number,
            "customer_id": self.customer_id,
            "customer_name": self.customer.name if self.customer else "Walk-in Customer",
            "customer_phone": self.customer.phone if self.customer else None,
            "user_id": self.user_id,
            "cashier_name": self.user.full_name if self.user else None,
            "subtotal": dec_to_float(self.subtotal),
            "discount_percent": dec_to_float(self.discount_percent),
            "discount_amount": dec_to_float(self.discount_amount),
            "gst_amount": dec_to_float(self.gst_amount),
            "total_amount": dec_to_float(self.total_amount),
            "paid_amount": dec_to_float(self.paid_amount),
            "outstanding_amount": dec_to_float(self.outstanding_amount),
            "loyalty_points_earned": int(self.loyalty_points_earned or 0),
            "payment_status": self.payment_status,
            "payment_method": primary_payment.payment_method if primary_payment else "CASH",
            "payment_reference": primary_payment.reference_number if primary_payment else None,
            "notes": self.notes,
            "billed_at": self.billed_at.isoformat() if self.billed_at else None,
            "item_count": len(self.items),
        }
        if include_items:
            data["items"] = [i.to_dict() for i in self.items]
            data["payments"] = [p.to_dict() for p in self.payments]
        return data


class BillItem(TimestampMixin, db.Model):
    __tablename__ = "bill_items"

    id = db.Column(db.Integer, primary_key=True)
    bill_id = db.Column(db.Integer, db.ForeignKey("bills.id"), nullable=False, index=True)
    product_id = db.Column(db.Integer, db.ForeignKey("products.id"), nullable=False, index=True)
    product_name_snapshot = db.Column(db.String(180), nullable=False)
    barcode_snapshot = db.Column(db.String(64), nullable=False)
    serial_number = db.Column(db.String(120), nullable=True)
    warranty_months = db.Column(db.Integer, nullable=False, default=0)
    quantity = db.Column(db.Integer, nullable=False)
    unit_price = db.Column(db.Numeric(12, 2), nullable=False)
    purchase_price_snapshot = db.Column(db.Numeric(12, 2), nullable=False, default=0.00)
    gst_percent = db.Column(db.Numeric(5, 2), nullable=False, default=0.00)
    gst_amount = db.Column(db.Numeric(12, 2), nullable=False, default=0.00)
    discount_amount = db.Column(db.Numeric(12, 2), nullable=False, default=0.00)
    line_total = db.Column(db.Numeric(14, 2), nullable=False)

    bill = db.relationship("Bill", back_populates="items")
    product = db.relationship("Product")

    def to_dict(self):
        return {
            "id": self.id,
            "bill_id": self.bill_id,
            "product_id": self.product_id,
            "product_name": self.product_name_snapshot,
            "barcode": self.barcode_snapshot,
            "serial_number": self.serial_number,
            "warranty_months": int(self.warranty_months or 0),
            "quantity": self.quantity,
            "unit_price": dec_to_float(self.unit_price),
            "gst_percent": dec_to_float(self.gst_percent),
            "gst_amount": dec_to_float(self.gst_amount),
            "discount_amount": dec_to_float(self.discount_amount),
            "line_total": dec_to_float(self.line_total),
        }


class Payment(TimestampMixin, db.Model):
    __tablename__ = "payments"

    id = db.Column(db.Integer, primary_key=True)
    bill_id = db.Column(db.Integer, db.ForeignKey("bills.id"), nullable=False, index=True)
    payment_method = db.Column(db.String(30), nullable=False, index=True)
    amount = db.Column(db.Numeric(14, 2), nullable=False)
    reference_number = db.Column(db.String(100), nullable=True)
    paid_at = db.Column(db.DateTime, nullable=False, default=utcnow, index=True)

    bill = db.relationship("Bill", back_populates="payments")

    def to_dict(self):
        return {
            "id": self.id,
            "bill_id": self.bill_id,
            "payment_method": self.payment_method,
            "amount": dec_to_float(self.amount),
            "reference_number": self.reference_number,
            "paid_at": self.paid_at.isoformat() if self.paid_at else None,
        }


class InventoryTransaction(TimestampMixin, db.Model):
    __tablename__ = "inventory_transactions"

    id = db.Column(db.Integer, primary_key=True)
    shop_id = db.Column(db.Integer, db.ForeignKey("shops.id"), nullable=False, default=1, index=True)
    product_id = db.Column(db.Integer, db.ForeignKey("products.id"), nullable=False, index=True)
    user_id = db.Column(db.Integer, db.ForeignKey("users.id"), nullable=False)
    transaction_type = db.Column(db.String(30), nullable=False, index=True)
    quantity_change = db.Column(db.Integer, nullable=False)
    previous_stock = db.Column(db.Integer, nullable=False)
    new_stock = db.Column(db.Integer, nullable=False)
    reference_type = db.Column(db.String(30), nullable=True)
    reference_id = db.Column(db.Integer, nullable=True)
    reason = db.Column(db.String(255), nullable=False)

    product = db.relationship("Product")
    user = db.relationship("User")

    def to_dict(self):
        return {
            "id": self.id,
            "shop_id": self.shop_id,
            "product_id": self.product_id,
            "product_name": self.product.name if self.product else None,
            "barcode": self.product.barcode if self.product else None,
            "user_id": self.user_id,
            "user_name": self.user.full_name if self.user else None,
            "transaction_type": self.transaction_type,
            "quantity_change": self.quantity_change,
            "previous_stock": self.previous_stock,
            "new_stock": self.new_stock,
            "reference_type": self.reference_type,
            "reference_id": self.reference_id,
            "reason": self.reason,
            "created_at": self.created_at.isoformat() if self.created_at else None,
        }


class ShopSettings(TimestampMixin, db.Model):
    __tablename__ = "shop_settings"

    id = db.Column(db.Integer, primary_key=True)
    shop_id = db.Column(db.Integer, db.ForeignKey("shops.id"), nullable=False, default=1, unique=True)
    shop_name = db.Column(db.String(150), nullable=False, default="RetailPro Electricals")
    tagline = db.Column(db.String(200), nullable=True)
    address = db.Column(db.Text, nullable=True)
    phone = db.Column(db.String(30), nullable=True)
    email = db.Column(db.String(150), nullable=True)
    gstin = db.Column(db.String(20), nullable=True)
    default_gst_percent = db.Column(db.Numeric(5, 2), nullable=False, default=18.00)
    invoice_prefix = db.Column(db.String(20), nullable=False, default="ELE")
    currency_symbol = db.Column(db.String(10), nullable=False, default="₹")
    currency_code = db.Column(db.String(10), nullable=False, default="INR")
    receipt_footer = db.Column(db.String(255), nullable=True)
    upi_id = db.Column(db.String(120), nullable=True)
    payment_qr_url = db.Column(db.String(500), nullable=True)
    logo_url = db.Column(db.String(500), nullable=True)
    logo_base64 = db.Column(db.Text, nullable=True)
    printer_width_mm = db.Column(db.Integer, nullable=False, default=58)
    printer_name = db.Column(db.String(120), nullable=True)
    low_stock_alerts_enabled = db.Column(db.Boolean, nullable=False, default=True)

    def to_dict(self):
        return {
            "id": self.id,
            "shop_id": self.shop_id,
            "shop_name": self.shop_name,
            "tagline": self.tagline,
            "address": self.address,
            "phone": self.phone,
            "email": self.email,
            "gstin": self.gstin,
            "default_gst_percent": dec_to_float(self.default_gst_percent),
            "invoice_prefix": self.invoice_prefix,
            "currency_symbol": self.currency_symbol,
            "currency_code": self.currency_code,
            "receipt_footer": self.receipt_footer,
            "upi_id": self.upi_id,
            "payment_qr_url": self.payment_qr_url,
            "logo_url": self.logo_url,
            "logo_base64": self.logo_base64,
            "printer_width_mm": int(self.printer_width_mm or 58),
            "printer_name": self.printer_name,
            "low_stock_alerts_enabled": bool(self.low_stock_alerts_enabled),
        }


class AuditLog(TimestampMixin, db.Model):
    __tablename__ = "audit_logs"

    id = db.Column(db.Integer, primary_key=True)
    shop_id = db.Column(db.Integer, db.ForeignKey("shops.id"), nullable=False, default=1, index=True)
    user_id = db.Column(db.Integer, db.ForeignKey("users.id"), nullable=True, index=True)
    action = db.Column(db.String(100), nullable=False)
    entity_type = db.Column(db.String(50), nullable=False)
    entity_id = db.Column(db.Integer, nullable=True)
    details = db.Column(db.Text, nullable=True)
    ip_address = db.Column(db.String(64), nullable=True)

    user = db.relationship("User")

    def to_dict(self):
        return {
            "id": self.id,
            "shop_id": self.shop_id,
            "user_id": self.user_id,
            "user_name": self.user.full_name if self.user else None,
            "action": self.action,
            "entity_type": self.entity_type,
            "entity_id": self.entity_id,
            "details": self.details,
            "ip_address": self.ip_address,
            "created_at": self.created_at.isoformat() if self.created_at else None,
        }


class Warranty(TimestampMixin, db.Model):
    __tablename__ = "warranties"

    id = db.Column(db.Integer, primary_key=True)
    shop_id = db.Column(db.Integer, db.ForeignKey("shops.id"), nullable=False, default=1, index=True)
    bill_id = db.Column(db.Integer, db.ForeignKey("bills.id"), nullable=True)
    product_id = db.Column(db.Integer, db.ForeignKey("products.id"), nullable=False)
    customer_id = db.Column(db.Integer, db.ForeignKey("customers.id"), nullable=True)
    product_name = db.Column(db.String(180), nullable=False)
    serial_number = db.Column(db.String(120), nullable=True, index=True)
    warranty_months = db.Column(db.Integer, nullable=False, default=12)
    purchase_date = db.Column(db.DateTime, nullable=False, default=utcnow)
    expiry_date = db.Column(db.DateTime, nullable=False, index=True)
    status = db.Column(db.String(30), nullable=False, default="ACTIVE")
    notes = db.Column(db.Text, nullable=True)

    product = db.relationship("Product")
    customer = db.relationship("Customer")
    bill = db.relationship("Bill")

    def to_dict(self):
        now = utcnow()
        days_left = (self.expiry_date - now).days if self.expiry_date else 0
        computed_status = self.status
        if self.status == "ACTIVE" and self.expiry_date and self.expiry_date < now:
            computed_status = "EXPIRED"
        return {
            "id": self.id,
            "shop_id": self.shop_id,
            "bill_id": self.bill_id,
            "invoice_number": self.bill.invoice_number if self.bill else None,
            "product_id": self.product_id,
            "product_name": self.product_name,
            "customer_id": self.customer_id,
            "customer_name": self.customer.name if self.customer else "Walk-in Customer",
            "customer_phone": self.customer.phone if self.customer else None,
            "serial_number": self.serial_number,
            "warranty_months": int(self.warranty_months or 0),
            "purchase_date": self.purchase_date.isoformat() if self.purchase_date else None,
            "expiry_date": self.expiry_date.isoformat() if self.expiry_date else None,
            "days_remaining": days_left,
            "expiring_soon": 0 <= days_left <= 30,
            "status": computed_status,
            "notes": self.notes,
        }


class Expense(TimestampMixin, db.Model):
    __tablename__ = "expenses"

    id = db.Column(db.Integer, primary_key=True)
    shop_id = db.Column(db.Integer, db.ForeignKey("shops.id"), nullable=False, default=1, index=True)
    user_id = db.Column(db.Integer, db.ForeignKey("users.id"), nullable=False)
    category = db.Column(db.String(80), nullable=False)
    title = db.Column(db.String(180), nullable=False)
    amount = db.Column(db.Numeric(14, 2), nullable=False)
    payment_method = db.Column(db.String(30), nullable=False, default="CASH")
    expense_date = db.Column(db.DateTime, nullable=False, default=utcnow, index=True)
    notes = db.Column(db.Text, nullable=True)

    user = db.relationship("User")

    def to_dict(self):
        return {
            "id": self.id,
            "shop_id": self.shop_id,
            "user_id": self.user_id,
            "user_name": self.user.full_name if self.user else None,
            "category": self.category,
            "title": self.title,
            "amount": dec_to_float(self.amount),
            "payment_method": self.payment_method,
            "expense_date": self.expense_date.isoformat() if self.expense_date else None,
            "notes": self.notes,
        }


class SalesReturn(TimestampMixin, db.Model):
    __tablename__ = "sales_returns"
    __table_args__ = (db.UniqueConstraint("shop_id", "return_number", name="uq_returns_shop_num"),)

    id = db.Column(db.Integer, primary_key=True)
    shop_id = db.Column(db.Integer, db.ForeignKey("shops.id"), nullable=False, default=1, index=True)
    return_number = db.Column(db.String(50), nullable=False)
    bill_id = db.Column(db.Integer, db.ForeignKey("bills.id"), nullable=False, index=True)
    customer_id = db.Column(db.Integer, db.ForeignKey("customers.id"), nullable=True)
    product_id = db.Column(db.Integer, db.ForeignKey("products.id"), nullable=False)
    user_id = db.Column(db.Integer, db.ForeignKey("users.id"), nullable=False)
    quantity = db.Column(db.Integer, nullable=False)
    refund_amount = db.Column(db.Numeric(14, 2), nullable=False, default=0.00)
    return_type = db.Column(db.String(30), nullable=False, default="REFUND")
    reason = db.Column(db.String(255), nullable=False)
    returned_at = db.Column(db.DateTime, nullable=False, default=utcnow, index=True)

    bill = db.relationship("Bill")
    customer = db.relationship("Customer")
    product = db.relationship("Product")
    user = db.relationship("User")
    items = db.relationship("SalesReturnItem", back_populates="sales_return", cascade="all, delete-orphan")

    def to_dict(self):
        return {
            "id": self.id,
            "shop_id": self.shop_id,
            "return_number": self.return_number,
            "bill_id": self.bill_id,
            "invoice_number": self.bill.invoice_number if self.bill else None,
            "customer_id": self.customer_id,
            "customer_name": self.customer.name if self.customer else "Walk-in Customer",
            "product_id": self.product_id,
            "product_name": self.product.name if self.product else None,
            "user_id": self.user_id,
            "user_name": self.user.full_name if self.user else None,
            "quantity": self.quantity,
            "refund_amount": dec_to_float(self.refund_amount),
            "return_type": self.return_type,
            "reason": self.reason,
            "returned_at": self.returned_at.isoformat() if self.returned_at else None,
            "items": [i.to_dict() for i in self.items],
        }


class UserRole(TimestampMixin, db.Model):
    __tablename__ = "user_roles"
    __table_args__ = (db.UniqueConstraint("user_id", "role_id", name="uq_user_role_pair"),)

    id = db.Column(db.Integer, primary_key=True)
    user_id = db.Column(db.Integer, db.ForeignKey("users.id"), nullable=False, index=True)
    role_id = db.Column(db.Integer, db.ForeignKey("roles.id"), nullable=False, index=True)


class SalesReturnItem(TimestampMixin, db.Model):
    __tablename__ = "sale_return_items"

    id = db.Column(db.Integer, primary_key=True)
    sales_return_id = db.Column(db.Integer, db.ForeignKey("sales_returns.id"), nullable=False, index=True)
    product_id = db.Column(db.Integer, db.ForeignKey("products.id"), nullable=False)
    quantity = db.Column(db.Integer, nullable=False)
    refund_amount = db.Column(db.Numeric(14, 2), nullable=False, default=0.00)

    sales_return = db.relationship("SalesReturn", back_populates="items")
    product = db.relationship("Product")

    def to_dict(self):
        return {
            "id": self.id,
            "sales_return_id": self.sales_return_id,
            "product_id": self.product_id,
            "product_name": self.product.name if self.product else None,
            "quantity": self.quantity,
            "refund_amount": dec_to_float(self.refund_amount),
        }


class MediaAsset(TimestampMixin, db.Model):
    __tablename__ = "media_assets"
    __table_args__ = (
        db.UniqueConstraint("shop_id", "file_key", name="uq_media_shop_file_key"),
        db.Index("idx_media_shop_type", "shop_id", "asset_type"),
    )

    id = db.Column(db.Integer, primary_key=True)
    shop_id = db.Column(db.Integer, db.ForeignKey("shops.id"), nullable=False, default=1, index=True)
    asset_type = db.Column(db.String(40), nullable=False)
    file_key = db.Column(db.String(120), nullable=False)
    object_key = db.Column(db.String(255), nullable=False, unique=True)
    mime_type = db.Column(db.String(64), nullable=False, default="image/jpeg")
    size_bytes = db.Column(db.Integer, nullable=False, default=0)
    storage_provider = db.Column(db.String(30), nullable=False, default="filesystem")
    checksum_sha256 = db.Column(db.String(64), nullable=True)
    public_url = db.Column(db.String(500), nullable=True)

    def to_dict(self):
        return {
            "id": self.id,
            "shop_id": self.shop_id,
            "asset_type": self.asset_type,
            "file_key": self.file_key,
            "object_key": self.object_key,
            "mime_type": self.mime_type,
            "size_bytes": self.size_bytes,
            "storage_provider": self.storage_provider,
            "public_url": self.public_url,
            "created_at": self.created_at.isoformat() if self.created_at else None,
        }


class StoredImage(TimestampMixin, db.Model):
    """Legacy fallback table retained read-only for pre-object-storage upgrades."""

    __tablename__ = "stored_images"

    id = db.Column(db.Integer, primary_key=True)
    shop_id = db.Column(db.Integer, db.ForeignKey("shops.id"), nullable=False, default=1, index=True)
    image_key = db.Column(db.String(120), nullable=False, unique=True, index=True)
    mime_type = db.Column(db.String(64), nullable=False, default="image/jpeg")
    data = db.Column(db.LargeBinary(length=(2**32) - 1), nullable=False)


class RevokedToken(TimestampMixin, db.Model):
    __tablename__ = "revoked_tokens"

    id = db.Column(db.Integer, primary_key=True)
    jti = db.Column(db.String(64), nullable=False, unique=True, index=True)
    token_type = db.Column(db.String(20), nullable=False, default="access")
    user_id = db.Column(db.Integer, db.ForeignKey("users.id"), nullable=True, index=True)
    expires_at = db.Column(db.DateTime, nullable=False, index=True)
