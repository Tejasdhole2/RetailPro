from decimal import Decimal
import random
from flask import Blueprint, g, request
from sqlalchemy import case, func, or_
from sqlalchemy.orm import joinedload
from ..extensions import db
from ..models import (
    InventoryTransaction,
    Product,
    Purchase,
    PurchaseItem,
    Supplier,
)
from ..utils.auth import auth_required, current_shop_id, log_audit, role_required
from ..utils.responses import error_response, parse_int_field, success_response, to_decimal

inventory_bp = Blueprint("inventory", __name__)


@inventory_bp.get("")
@auth_required
def get_inventory():
    shop_id = current_shop_id()
    search = (request.args.get("search") or "").strip()
    status_filter = (request.args.get("status") or "").strip().upper()
    page = max(1, request.args.get("page", 1, type=int))
    per_page = min(100, max(1, request.args.get("per_page", 30, type=int)))

    query = Product.query.options(
        joinedload(Product.category), joinedload(Product.supplier)
    ).filter(Product.shop_id == shop_id, Product.is_active.is_(True))
    if search:
        like = f"%{search}%"
        query = query.filter(
            or_(
                Product.name.ilike(like),
                Product.barcode.ilike(like),
                Product.sku.ilike(like),
                Product.brand.ilike(like),
            )
        )
    if status_filter == "LOW_STOCK":
        query = query.filter(Product.quantity > 0, Product.quantity <= Product.low_stock_threshold)
    elif status_filter == "OUT_OF_STOCK":
        query = query.filter(Product.quantity <= 0)
    elif status_filter == "IN_STOCK":
        query = query.filter(Product.quantity > Product.low_stock_threshold)

    pagination = query.order_by(Product.quantity.asc(), Product.name.asc()).paginate(
        page=page, per_page=per_page, error_out=False
    )

    inv_agg = (
        db.session.query(
            func.count(Product.id).label("total_products"),
            func.coalesce(func.sum(Product.quantity), 0).label("total_units"),
            func.coalesce(
                func.sum(case((db.and_(Product.quantity > 0, Product.quantity <= Product.low_stock_threshold), 1), else_=0)),
                0,
            ).label("low_count"),
            func.coalesce(
                func.sum(case((Product.quantity <= 0, 1), else_=0)),
                0,
            ).label("out_count"),
            func.coalesce(func.sum(Product.purchase_price * Product.quantity), 0).label("total_value"),
        )
        .filter(Product.shop_id == shop_id, Product.is_active.is_(True))
        .first()
    )

    return success_response(
        {
            "summary": {
                "total_products": int(inv_agg.total_products or 0),
                "total_units": int(inv_agg.total_units or 0),
                "low_stock_count": int(inv_agg.low_count or 0),
                "out_of_stock_count": int(inv_agg.out_count or 0),
                "inventory_cost_value": round(float(inv_agg.total_value or 0), 2),
            },
            "items": [p.to_dict() for p in pagination.items],
        },
        meta={
            "page": page,
            "per_page": per_page,
            "total": pagination.total,
            "pages": pagination.pages,
        },
    )


@inventory_bp.get("/transactions")
@auth_required
def list_transactions():
    shop_id = current_shop_id()
    product_id = request.args.get("product_id", type=int)
    tx_type = (request.args.get("type") or "").strip().upper()
    page = max(1, request.args.get("page", 1, type=int))
    per_page = min(100, max(1, request.args.get("per_page", 30, type=int)))

    query = InventoryTransaction.query.options(
        joinedload(InventoryTransaction.product), joinedload(InventoryTransaction.user)
    ).filter(InventoryTransaction.shop_id == shop_id)
    if product_id:
        query = query.filter(InventoryTransaction.product_id == product_id)
    if tx_type:
        query = query.filter(InventoryTransaction.transaction_type == tx_type)

    pagination = query.order_by(InventoryTransaction.created_at.desc(), InventoryTransaction.id.desc()).paginate(
        page=page, per_page=per_page, error_out=False
    )
    return success_response(
        [t.to_dict() for t in pagination.items],
        meta={
            "page": page,
            "per_page": per_page,
            "total": pagination.total,
            "pages": pagination.pages,
        },
    )


@inventory_bp.post("/stock-in")
@role_required("admin")
def stock_in():
    """Record stock-in / supplier purchase entry atomically."""
    shop_id = current_shop_id()
    data = request.get_json(silent=True) or {}

    items = data.get("items")
    if not items:
        product_id = data.get("product_id")
        quantity = data.get("quantity")
        unit_cost = data.get("unit_cost")
        if product_id and quantity:
            items = [{"product_id": product_id, "quantity": quantity, "unit_cost": unit_cost}]
        else:
            return error_response("Provide items list or product_id and quantity", 400)

    supplier_id = data.get("supplier_id")
    supplier = None
    if supplier_id is not None:
        supplier = Supplier.query.filter_by(id=supplier_id, shop_id=shop_id).first()
        if not supplier:
            return error_response("Supplier not found", 404)

    notes = (data.get("notes") or data.get("reason") or "Stock purchase entry").strip()

    try:
        purchase_number = f"PO-{random.randint(100000, 999999)}"
        while Purchase.query.filter_by(shop_id=shop_id, purchase_number=purchase_number).first():
            purchase_number = f"PO-{random.randint(100000, 999999)}"

        purchase = Purchase(
            shop_id=shop_id,
            purchase_number=purchase_number,
            supplier_id=supplier_id,
            user_id=g.current_user.id,
            total_amount=Decimal("0.00"),
            notes=notes,
        )
        db.session.add(purchase)
        db.session.flush()

        total_amount = Decimal("0.00")
        updated_products = []

        for row in items:
            pid = int(row["product_id"])
            qty = int(row["quantity"])
            if qty <= 0:
                db.session.rollback()
                return error_response("Stock-in quantity must be positive", 400)

            product = (
                db.session.query(Product)
                .filter(Product.id == pid, Product.shop_id == shop_id, Product.is_active.is_(True))
                .with_for_update()
                .first()
            )
            if not product:
                db.session.rollback()
                return error_response(f"Product ID {pid} not found", 404)

            cost = (
                to_decimal(row["unit_cost"])
                if row.get("unit_cost") is not None
                else Decimal(str(product.purchase_price))
            )
            if cost < 0:
                db.session.rollback()
                return error_response("Unit cost cannot be negative", 400)

            line_cost = (cost * qty).quantize(Decimal("0.01"))
            total_amount += line_cost

            prev_stock = product.quantity
            new_stock = prev_stock + qty
            product.quantity = new_stock
            if row.get("unit_cost") is not None:
                product.purchase_price = cost

            db.session.add(
                PurchaseItem(
                    purchase_id=purchase.id,
                    product_id=product.id,
                    quantity=qty,
                    unit_cost=cost,
                    total_cost=line_cost,
                )
            )
            db.session.add(
                InventoryTransaction(
                    shop_id=shop_id,
                    product_id=product.id,
                    user_id=g.current_user.id,
                    transaction_type="STOCK_IN",
                    quantity_change=qty,
                    previous_stock=prev_stock,
                    new_stock=new_stock,
                    reference_type="PURCHASE",
                    reference_id=purchase.id,
                    reason=notes,
                )
            )
            updated_products.append(product.to_dict())

        purchase.total_amount = total_amount
        paid = (
            min(total_amount, max(Decimal("0.00"), to_decimal(data["paid_amount"])))
            if data.get("paid_amount") is not None
            else total_amount
        )
        purchase.paid_amount = paid
        due = (total_amount - paid).quantize(Decimal("0.01"))
        purchase.payment_status = "PAID" if due == Decimal("0.00") else ("CREDIT" if paid == Decimal("0.00") else "PARTIAL")
        if supplier and due > Decimal("0.00"):
            supplier.outstanding_balance = (Decimal(str(supplier.outstanding_balance or 0)) + due).quantize(Decimal("0.01"))

        log_audit("STOCK_IN", "purchase", purchase.id, f"Stock-in {purchase_number}, amount={total_amount}")
        db.session.commit()
    except Exception as ex:
        db.session.rollback()
        return error_response(f"Failed to record stock-in: {str(ex)}", 400)

    return success_response(
        {"purchase": purchase.to_dict(include_items=True), "products": updated_products},
        message="Stock added successfully",
        status_code=201,
    )


@inventory_bp.post("/adjustment")
@role_required("admin")
def adjust_stock():
    shop_id = current_shop_id()
    data = request.get_json(silent=True) or {}
    product_id = data.get("product_id")
    quantity_change = data.get("quantity_change")
    reason = (data.get("reason") or "").strip()

    if product_id is None or quantity_change is None or not reason:
        return error_response("product_id, quantity_change, and reason are required", 400)

    try:
        pid = parse_int_field(product_id, "product_id")
        delta = parse_int_field(quantity_change, "quantity_change")
    except ValueError as ex:
        return error_response(str(ex), 400)

    if delta == 0:
        return error_response("quantity_change cannot be zero", 400)

    product = (
        db.session.query(Product)
        .filter(Product.id == pid, Product.shop_id == shop_id, Product.is_active.is_(True))
        .with_for_update()
        .first()
    )
    if not product:
        db.session.rollback()
        return error_response("Product not found", 404)

    prev_stock = product.quantity
    new_stock = prev_stock + delta
    if new_stock < 0:
        db.session.rollback()
        return error_response(
            f"Adjustment would result in negative stock (current: {prev_stock}, change: {delta})",
            400,
        )

    product.quantity = new_stock
    tx_type = "ADJUSTMENT_ADD" if delta > 0 else "ADJUSTMENT_SUB"
    tx = InventoryTransaction(
        shop_id=shop_id,
        product_id=product.id,
        user_id=g.current_user.id,
        transaction_type=tx_type,
        quantity_change=delta,
        previous_stock=prev_stock,
        new_stock=new_stock,
        reference_type="ADJUSTMENT",
        reason=reason,
    )
    db.session.add(tx)
    log_audit("STOCK_ADJUSTMENT", "product", product.id, f"{tx_type} {delta}: {reason}")
    db.session.commit()

    return success_response(
        {"product": product.to_dict(), "transaction": tx.to_dict()},
        message="Stock adjusted successfully",
    )
