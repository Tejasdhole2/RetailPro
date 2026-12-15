from datetime import datetime, timedelta, timezone
from decimal import Decimal
import random
from flask import Blueprint, g, request
from sqlalchemy import or_
from sqlalchemy.orm import joinedload, selectinload
from ..extensions import db
from ..models import (
    Bill,
    BillItem,
    Customer,
    Expense,
    InventoryTransaction,
    Product,
    SalesReturn,
    SalesReturnItem,
    Warranty,
)
from ..utils.auth import auth_required, current_shop_id, log_audit, role_required
from ..utils.responses import error_response, parse_date_str, parse_int_field, success_response, to_decimal

warranties_bp = Blueprint("warranties", __name__)
expenses_bp = Blueprint("expenses", __name__)
returns_bp = Blueprint("returns", __name__)


@warranties_bp.get("")
@auth_required
def list_warranties():
    shop_id = current_shop_id()
    search = (request.args.get("search") or "").strip()
    status = (request.args.get("status") or "").strip().upper()
    customer_id = request.args.get("customer_id", type=int)

    query = Warranty.query.options(
        joinedload(Warranty.bill), joinedload(Warranty.customer)
    ).filter(Warranty.shop_id == shop_id)
    if customer_id:
        query = query.filter(Warranty.customer_id == customer_id)
    if search:
        like = f"%{search}%"
        query = query.outerjoin(Customer).filter(
            or_(
                Warranty.product_name.ilike(like),
                Warranty.serial_number.ilike(like),
                Customer.name.ilike(like),
                Customer.phone.ilike(like),
            )
        )
    now = datetime.now(timezone.utc).replace(tzinfo=None)
    if status == "EXPIRING":
        query = query.filter(
            Warranty.status == "ACTIVE",
            Warranty.expiry_date >= now,
            Warranty.expiry_date <= now + timedelta(days=30),
        )
    elif status == "EXPIRED":
        query = query.filter(Warranty.expiry_date < now)
    elif status in {"ACTIVE", "CLAIMED", "REPLACED"}:
        query = query.filter(Warranty.status == status)

    page = request.args.get("page", type=int)
    per_page = min(100, max(1, request.args.get("per_page", 50, type=int)))
    ordered = query.order_by(Warranty.expiry_date.asc())
    if page is not None:
        pagination = ordered.paginate(page=max(1, page), per_page=per_page, error_out=False)
        return success_response(
            [w.to_dict() for w in pagination.items],
            meta={"page": max(1, page), "per_page": per_page, "total": pagination.total, "pages": pagination.pages},
        )
    items = ordered.limit(100).all()
    return success_response([w.to_dict() for w in items])


@warranties_bp.post("")
@auth_required
def create_warranty():
    shop_id = current_shop_id()
    data = request.get_json(silent=True) or {}
    try:
        product_id = parse_int_field(data.get("product_id"), "product_id")
    except ValueError as ex:
        return error_response(str(ex), 400)
    product = Product.query.filter_by(id=product_id, shop_id=shop_id).first()
    if not product:
        return error_response("Product not found", 404)

    try:
        months = parse_int_field(data.get("warranty_months"), "warranty_months", default=product.warranty_months or 12)
        customer_id = (
            parse_int_field(data.get("customer_id"), "customer_id")
            if data.get("customer_id") is not None and str(data.get("customer_id")).strip() != ""
            else None
        )
        bill_id = (
            parse_int_field(data.get("bill_id"), "bill_id")
            if data.get("bill_id") is not None and str(data.get("bill_id")).strip() != ""
            else None
        )
    except ValueError as ex:
        return error_response(str(ex), 400)

    if months <= 0:
        months = 12
    if customer_id is not None and not Customer.query.filter_by(id=customer_id, shop_id=shop_id).first():
        return error_response("Customer not found", 404)
    if bill_id is not None and not Bill.query.filter_by(id=bill_id, shop_id=shop_id).first():
        return error_response("Bill not found", 404)

    now = datetime.now(timezone.utc).replace(tzinfo=None)
    w = Warranty(
        shop_id=shop_id,
        bill_id=bill_id,
        product_id=product.id,
        customer_id=customer_id,
        product_name=product.name,
        serial_number=(data.get("serial_number") or product.serial_number or "").strip() or None,
        warranty_months=months,
        purchase_date=now,
        expiry_date=now + timedelta(days=30 * months),
        status="ACTIVE",
        notes=(data.get("notes") or "").strip() or None,
    )
    db.session.add(w)
    db.session.flush()
    log_audit("CREATE_WARRANTY", "warranty", w.id, f"Registered {months}m warranty for {product.name}")
    db.session.commit()
    return success_response(w.to_dict(), message="Warranty registered", status_code=201)


@warranties_bp.put("/<int:warranty_id>")
@auth_required
def update_warranty(warranty_id):
    shop_id = current_shop_id()
    w = Warranty.query.filter_by(id=warranty_id, shop_id=shop_id).first()
    if not w:
        return error_response("Warranty record not found", 404)
    data = request.get_json(silent=True) or {}
    if "status" in data and str(data["status"]).upper() in {"ACTIVE", "CLAIMED", "REPLACED", "EXPIRED"}:
        w.status = str(data["status"]).upper()
    if "serial_number" in data:
        w.serial_number = (data["serial_number"] or "").strip() or None
    if "notes" in data:
        w.notes = (data["notes"] or "").strip() or None
    log_audit("UPDATE_WARRANTY", "warranty", w.id, f"Warranty status={w.status}")
    db.session.commit()
    return success_response(w.to_dict(), message="Warranty updated")


@expenses_bp.get("")
@auth_required
def list_expenses():
    shop_id = current_shop_id()
    try:
        start_date = parse_date_str(request.args.get("start_date"), "start_date")
        end_date = parse_date_str(request.args.get("end_date"), "end_date")
    except ValueError as ex:
        return error_response(str(ex), 400)
    category = (request.args.get("category") or "").strip()

    query = Expense.query.options(joinedload(Expense.user)).filter(Expense.shop_id == shop_id)
    if start_date:
        query = query.filter(Expense.expense_date >= f"{start_date} 00:00:00")
    if end_date:
        query = query.filter(Expense.expense_date <= f"{end_date} 23:59:59")
    if category:
        query = query.filter(Expense.category.ilike(f"%{category}%"))

    rows = query.order_by(Expense.expense_date.desc(), Expense.id.desc()).limit(100).all()
    total = round(sum(float(e.amount) for e in rows), 2)
    return success_response({"total": total, "items": [e.to_dict() for e in rows]})


@expenses_bp.post("")
@auth_required
def create_expense():
    shop_id = current_shop_id()
    data = request.get_json(silent=True) or {}
    title = (data.get("title") or "").strip()
    category = (data.get("category") or "General").strip()
    if not title:
        return error_response("Expense title is required", 400)
    try:
        amount = to_decimal(data.get("amount", 0))
    except ValueError as ex:
        return error_response(str(ex), 400)
    if amount <= 0:
        return error_response("Expense amount must be greater than zero", 400)

    exp = Expense(
        shop_id=shop_id,
        user_id=g.current_user.id,
        category=category,
        title=title,
        amount=amount,
        payment_method=(data.get("payment_method") or "CASH").strip().upper(),
        notes=(data.get("notes") or "").strip() or None,
    )
    db.session.add(exp)
    db.session.flush()
    log_audit("CREATE_EXPENSE", "expense", exp.id, f"Recorded expense {title} amount={amount}")
    db.session.commit()
    return success_response(exp.to_dict(), message="Expense saved", status_code=201)


@expenses_bp.delete("/<int:expense_id>")
@role_required("admin")
def delete_expense(expense_id):
    exp = Expense.query.filter_by(id=expense_id, shop_id=current_shop_id()).first()
    if not exp:
        return error_response("Expense not found", 404)
    log_audit("DELETE_EXPENSE", "expense", exp.id, f"Deleted expense {exp.title}")
    db.session.delete(exp)
    db.session.commit()
    return success_response(None, message="Expense deleted")


@returns_bp.get("")
@auth_required
def list_returns():
    page = request.args.get("page", type=int)
    per_page = min(100, max(1, request.args.get("per_page", 50, type=int)))
    query = SalesReturn.query.options(
        joinedload(SalesReturn.bill),
        joinedload(SalesReturn.customer),
        joinedload(SalesReturn.product),
        joinedload(SalesReturn.user),
        selectinload(SalesReturn.items),
    ).filter(SalesReturn.shop_id == current_shop_id()).order_by(
        SalesReturn.returned_at.desc(), SalesReturn.id.desc()
    )
    if page is not None:
        pagination = query.paginate(page=max(1, page), per_page=per_page, error_out=False)
        return success_response(
            [r.to_dict() for r in pagination.items],
            meta={"page": max(1, page), "per_page": per_page, "total": pagination.total, "pages": pagination.pages},
        )
    rows = query.limit(100).all()
    return success_response([r.to_dict() for r in rows])


@returns_bp.post("")
@auth_required
def create_return():
    shop_id = current_shop_id()
    data = request.get_json(silent=True) or {}
    try:
        bill_id = parse_int_field(data.get("bill_id"), "bill_id")
        product_id = parse_int_field(data.get("product_id"), "product_id")
        qty = parse_int_field(data.get("quantity"), "quantity", default=0)
    except ValueError as ex:
        return error_response(str(ex), 400)
    return_type = (data.get("return_type") or "REFUND").strip().upper()
    reason = (data.get("reason") or "Customer return / exchange").strip()

    if qty <= 0:
        return error_response("bill_id, product_id, and positive quantity are required", 400)
    if return_type not in {"REFUND", "REPLACEMENT", "EXCHANGE"}:
        return error_response("return_type must be REFUND, REPLACEMENT, or EXCHANGE", 400)

    bill = Bill.query.filter_by(id=bill_id, shop_id=shop_id).first()
    if not bill:
        return error_response("Bill not found", 404)
    bill_item = BillItem.query.filter_by(bill_id=bill.id, product_id=product_id).first()
    if not bill_item:
        return error_response("Product was not purchased on this bill", 400)

    already_returned = sum(
        r.quantity
        for r in SalesReturn.query.filter_by(shop_id=shop_id, bill_id=bill.id, product_id=product_id).all()
    )
    if qty > (bill_item.quantity - already_returned):
        return error_response(
            f"Return quantity exceeds remaining returnable qty ({bill_item.quantity - already_returned})",
            400,
        )

    product = (
        db.session.query(Product)
        .filter(Product.id == product_id, Product.shop_id == shop_id)
        .with_for_update()
        .first()
    )
    if not product:
        return error_response("Product not found", 404)

    unit_effective = Decimal(str(bill_item.line_total)) / Decimal(bill_item.quantity)
    refund_amount = (unit_effective * qty).quantize(Decimal("0.01")) if return_type == "REFUND" else Decimal("0.00")

    return_number = f"RET-{random.randint(100000, 999999)}"
    while SalesReturn.query.filter_by(shop_id=shop_id, return_number=return_number).first():
        return_number = f"RET-{random.randint(100000, 999999)}"

    sr = SalesReturn(
        shop_id=shop_id,
        return_number=return_number,
        bill_id=bill.id,
        customer_id=bill.customer_id,
        product_id=product.id,
        user_id=g.current_user.id,
        quantity=qty,
        refund_amount=refund_amount,
        return_type=return_type,
        reason=reason,
    )
    db.session.add(sr)
    db.session.flush()
    db.session.add(
        SalesReturnItem(
            sales_return_id=sr.id,
            product_id=product.id,
            quantity=qty,
            refund_amount=refund_amount,
        )
    )

    if return_type in {"REFUND", "EXCHANGE"}:
        prev_stock = product.quantity
        product.quantity = prev_stock + qty
        db.session.add(
            InventoryTransaction(
                shop_id=shop_id,
                product_id=product.id,
                user_id=g.current_user.id,
                transaction_type="RETURN",
                quantity_change=qty,
                previous_stock=prev_stock,
                new_stock=product.quantity,
                reference_type="SALES_RETURN",
                reference_id=sr.id,
                reason=f"{return_type} for {bill.invoice_number}: {reason}",
            )
        )
    else:
        # REPLACEMENT sends out a fresh replacement unit if available
        if product.quantity < qty:
            db.session.rollback()
            return error_response(f"Insufficient stock to issue replacement ({product.quantity} available)", 409)
        prev_stock = product.quantity
        product.quantity = prev_stock - qty
        db.session.add(
            InventoryTransaction(
                shop_id=shop_id,
                product_id=product.id,
                user_id=g.current_user.id,
                transaction_type="REPLACEMENT",
                quantity_change=-qty,
                previous_stock=prev_stock,
                new_stock=product.quantity,
                reference_type="SALES_RETURN",
                reference_id=sr.id,
                reason=f"Warranty replacement for {bill.invoice_number}: {reason}",
            )
        )
        for w in Warranty.query.filter_by(bill_id=bill.id, product_id=product.id, shop_id=shop_id).all():
            w.status = "REPLACED"

    if refund_amount > Decimal("0.00"):
        bill_due = Decimal(str(bill.outstanding_amount or 0))
        if bill_due > Decimal("0.00"):
            applied_to_due = min(bill_due, refund_amount)
            bill.outstanding_amount = (bill_due - applied_to_due).quantize(Decimal("0.01"))
            if bill.outstanding_amount == Decimal("0.00"):
                bill.payment_status = "PAID"
        if bill.customer_id:
            customer = Customer.query.filter_by(id=bill.customer_id, shop_id=shop_id).first()
            if customer:
                customer.outstanding_balance = max(
                    Decimal("0.00"), Decimal(str(customer.outstanding_balance or 0)) - refund_amount
                )

    log_audit("CREATE_RETURN", "sales_return", sr.id, f"{return_type} x{qty} on {bill.invoice_number}")
    db.session.commit()
    return success_response(sr.to_dict(), message=f"{return_type.title()} recorded", status_code=201)
