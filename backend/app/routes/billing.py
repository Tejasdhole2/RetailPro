from datetime import datetime, timedelta, timezone
from decimal import Decimal, ROUND_HALF_UP
import random
from flask import Blueprint, Response, g, request
from sqlalchemy import or_
from sqlalchemy.orm import joinedload, selectinload
from ..extensions import db
from ..models import (
    Bill,
    BillItem,
    Customer,
    InventoryTransaction,
    Payment,
    Product,
    ShopSettings,
    Warranty,
)
from ..utils.auth import auth_required, current_shop_id, log_audit, role_required
from ..utils.pdf_invoice import build_invoice_pdf
from ..utils.responses import error_response, parse_date_str, success_response, to_decimal

billing_bp = Blueprint("billing", __name__)

VALID_PAYMENT_METHODS = {"CASH", "ONLINE", "UPI", "CARD", "CREDIT", "OTHER"}


def _quantize(val: Decimal) -> Decimal:
    return val.quantize(Decimal("0.01"), rounding=ROUND_HALF_UP)


def _generate_invoice_number(shop_id: int, prefix: str) -> str:
    date_part = datetime.now(timezone.utc).strftime("%Y%m%d")
    for _ in range(30):
        suffix = random.randint(1000, 9999)
        candidate = f"{prefix}-{date_part}-{suffix}"
        if not Bill.query.filter_by(shop_id=shop_id, invoice_number=candidate).first():
            return candidate
    raise RuntimeError("Could not generate unique invoice number")


@billing_bp.post("")
@auth_required
def create_bill():
    shop_id = current_shop_id()
    data = request.get_json(silent=True) or {}
    items_input = data.get("items") or []
    if not isinstance(items_input, list) or len(items_input) == 0:
        return error_response("At least one product item is required to create a bill", 400)

    client_request_id = (data.get("client_request_id") or "").strip() or None
    if client_request_id:
        existing = Bill.query.filter_by(client_request_id=client_request_id, shop_id=shop_id).first()
        if existing:
            return success_response(
                existing.to_dict(include_items=True),
                message="Bill already processed",
                status_code=200,
            )

    payment_method = (data.get("payment_method") or "CASH").strip().upper()
    if payment_method not in VALID_PAYMENT_METHODS:
        return error_response("Invalid payment method. Choose CASH, UPI, CARD, CREDIT, or OTHER.", 400)

    customer_id = data.get("customer_id")
    if customer_id is not None:
        customer = Customer.query.filter_by(id=customer_id, shop_id=shop_id, is_active=True).first()
        if not customer:
            return error_response("Selected customer not found", 404)
    else:
        customer = None

    try:
        discount_percent = to_decimal(data.get("discount_percent", 0))
        discount_amount_input = to_decimal(data.get("discount_amount", 0))
    except ValueError as ex:
        return error_response(str(ex), 400)

    if discount_percent < 0 or discount_percent > 100:
        return error_response("Discount percentage must be between 0 and 100", 400)
    if discount_amount_input < 0:
        return error_response("Discount amount cannot be negative", 400)

    # Aggregate quantities and capture serial overrides by product_id
    qty_by_product = {}
    serial_by_product = {}
    for row in items_input:
        pid = row.get("product_id")
        qty = row.get("quantity")
        if pid is None or qty is None:
            return error_response("Each item must include product_id and quantity", 400)
        try:
            pid = int(pid)
            qty = int(qty)
        except (TypeError, ValueError):
            return error_response("Invalid product_id or quantity", 400)
        if qty <= 0:
            return error_response("Item quantity must be greater than zero", 400)
        qty_by_product[pid] = qty_by_product.get(pid, 0) + qty
        if row.get("serial_number"):
            serial_by_product[pid] = str(row["serial_number"]).strip()

    try:
        locked_products = {}
        for pid in sorted(qty_by_product.keys()):
            product = (
                db.session.query(Product)
                .filter(Product.id == pid, Product.shop_id == shop_id, Product.is_active.is_(True))
                .with_for_update()
                .first()
            )
            if not product:
                db.session.rollback()
                return error_response(f"Product ID {pid} not found", 404)
            req_qty = qty_by_product[pid]
            if product.quantity < req_qty:
                db.session.rollback()
                return error_response(
                    f"Insufficient stock for '{product.name}'. Available: {product.quantity}, Requested: {req_qty}",
                    409,
                )
            locked_products[pid] = product

        line_entries = []
        subtotal = Decimal("0.00")
        for pid, req_qty in qty_by_product.items():
            product = locked_products[pid]
            unit_price = Decimal(str(product.selling_price))
            line_sub = _quantize(unit_price * req_qty)
            subtotal += line_sub
            line_entries.append(
                {
                    "product": product,
                    "quantity": req_qty,
                    "unit_price": unit_price,
                    "line_sub": line_sub,
                    "gst_percent": Decimal(str(product.gst_percent)),
                    "serial_number": serial_by_product.get(pid) or product.serial_number,
                }
            )

        if discount_percent > 0:
            total_discount = _quantize(subtotal * discount_percent / Decimal("100"))
        else:
            total_discount = min(discount_amount_input, subtotal)

        remaining_discount = total_discount
        total_gst = Decimal("0.00")
        grand_total = Decimal("0.00")

        for idx, entry in enumerate(line_entries):
            if total_discount == Decimal("0.00") or subtotal == Decimal("0.00"):
                line_discount = Decimal("0.00")
            elif idx == len(line_entries) - 1:
                line_discount = remaining_discount
            else:
                line_discount = _quantize((entry["line_sub"] / subtotal) * total_discount)
                remaining_discount -= line_discount

            taxable = entry["line_sub"] - line_discount
            line_gst = _quantize(taxable * entry["gst_percent"] / Decimal("100"))
            line_total = _quantize(taxable + line_gst)

            entry["line_discount"] = line_discount
            entry["line_gst"] = line_gst
            entry["line_total"] = line_total

            total_gst += line_gst
            grand_total += line_total

        grand_total = _quantize(grand_total)
        if payment_method == "CREDIT":
            paid_amount = Decimal("0.00")
        elif data.get("paid_amount") is not None:
            paid_amount = min(grand_total, max(Decimal("0.00"), _quantize(to_decimal(data["paid_amount"]))))
        else:
            paid_amount = grand_total

        outstanding_amount = _quantize(grand_total - paid_amount)
        if outstanding_amount > Decimal("0.00") and not customer:
            db.session.rollback()
            return error_response("Select a customer to record credit or partial payment", 400)

        payment_status = "PAID" if outstanding_amount == Decimal("0.00") else ("CREDIT" if paid_amount == Decimal("0.00") else "PARTIAL")
        loyalty_earned = int(paid_amount // Decimal("100"))

        settings = ShopSettings.query.filter_by(shop_id=shop_id).first()
        prefix = settings.invoice_prefix if settings and settings.invoice_prefix else "ELE"
        invoice_number = _generate_invoice_number(shop_id, prefix)

        now_dt = datetime.now(timezone.utc).replace(tzinfo=None)
        bill = Bill(
            shop_id=shop_id,
            invoice_number=invoice_number,
            client_request_id=client_request_id,
            customer_id=customer.id if customer else None,
            user_id=g.current_user.id,
            subtotal=_quantize(subtotal),
            discount_percent=_quantize(discount_percent),
            discount_amount=_quantize(total_discount),
            gst_amount=_quantize(total_gst),
            total_amount=grand_total,
            paid_amount=paid_amount,
            outstanding_amount=outstanding_amount,
            loyalty_points_earned=loyalty_earned,
            payment_status=payment_status,
            notes=(data.get("notes") or "").strip() or None,
            billed_at=now_dt,
        )
        db.session.add(bill)
        db.session.flush()

        for entry in line_entries:
            product = entry["product"]
            req_qty = entry["quantity"]
            prev_stock = product.quantity
            new_stock = prev_stock - req_qty
            product.quantity = new_stock

            db.session.add(
                BillItem(
                    bill_id=bill.id,
                    product_id=product.id,
                    product_name_snapshot=product.name,
                    barcode_snapshot=product.barcode,
                    serial_number=entry["serial_number"],
                    warranty_months=int(product.warranty_months or 0),
                    quantity=req_qty,
                    unit_price=entry["unit_price"],
                    purchase_price_snapshot=Decimal(str(product.purchase_price)),
                    gst_percent=entry["gst_percent"],
                    gst_amount=entry["line_gst"],
                    discount_amount=entry["line_discount"],
                    line_total=entry["line_total"],
                )
            )
            db.session.add(
                InventoryTransaction(
                    shop_id=shop_id,
                    product_id=product.id,
                    user_id=g.current_user.id,
                    transaction_type="SALE",
                    quantity_change=-req_qty,
                    previous_stock=prev_stock,
                    new_stock=new_stock,
                    reference_type="BILL",
                    reference_id=bill.id,
                    reason=f"Sold via invoice {invoice_number}",
                )
            )

            w_months = int(product.warranty_months or 0)
            if w_months > 0:
                expiry_dt = now_dt + timedelta(days=30 * w_months)
                db.session.add(
                    Warranty(
                        shop_id=shop_id,
                        bill_id=bill.id,
                        product_id=product.id,
                        customer_id=customer.id if customer else None,
                        product_name=product.name,
                        serial_number=entry["serial_number"],
                        warranty_months=w_months,
                        purchase_date=now_dt,
                        expiry_date=expiry_dt,
                        status="ACTIVE",
                        notes=f"Auto-registered via invoice {invoice_number}",
                    )
                )

        if paid_amount > Decimal("0.00"):
            db.session.add(
                Payment(
                    bill_id=bill.id,
                    payment_method=payment_method,
                    amount=paid_amount,
                    reference_number=(data.get("payment_reference") or "").strip() or None,
                )
            )

        if customer:
            customer.total_purchases = _quantize(Decimal(str(customer.total_purchases)) + grand_total)
            customer.outstanding_balance = _quantize(Decimal(str(customer.outstanding_balance or 0)) + outstanding_amount)
            customer.loyalty_points = int(customer.loyalty_points or 0) + loyalty_earned
            customer.visit_count = (customer.visit_count or 0) + 1

        log_audit(
            "CREATE_BILL",
            "bill",
            bill.id,
            f"Generated invoice {invoice_number} total={bill.total_amount} status={payment_status}",
        )
        db.session.commit()
    except Exception:
        db.session.rollback()
        return error_response("Unable to complete billing transaction right now. Please try again.", 500)

    return success_response(
        bill.to_dict(include_items=True),
        message=f"Bill {bill.invoice_number} created successfully",
        status_code=201,
    )


@billing_bp.post("/<int:bill_id>/collect-payment")
@auth_required
def collect_bill_payment(bill_id):
    shop_id = current_shop_id()
    bill = (
        db.session.query(Bill)
        .filter(Bill.id == bill_id, Bill.shop_id == shop_id)
        .with_for_update()
        .first()
    )
    if not bill:
        return error_response("Bill not found", 404)

    data = request.get_json(silent=True) or {}
    try:
        amount = _quantize(to_decimal(data.get("amount", 0)))
    except ValueError as ex:
        return error_response(str(ex), 400)
    if amount <= 0:
        return error_response("Payment amount must be greater than zero", 400)

    due = Decimal(str(bill.outstanding_amount or 0))
    if due <= Decimal("0.00"):
        return error_response("Bill is already fully paid", 400)
    applied = min(due, amount)
    method = (data.get("payment_method") or "CASH").strip().upper()
    if method not in VALID_PAYMENT_METHODS - {"CREDIT"}:
        method = "CASH"

    bill.paid_amount = _quantize(Decimal(str(bill.paid_amount or 0)) + applied)
    bill.outstanding_amount = _quantize(due - applied)
    bill.payment_status = "PAID" if bill.outstanding_amount == Decimal("0.00") else "PARTIAL"
    db.session.add(
        Payment(
            bill_id=bill.id,
            payment_method=method,
            amount=applied,
            reference_number=(data.get("payment_reference") or "").strip() or None,
        )
    )
    if bill.customer_id:
        customer = (
            db.session.query(Customer)
            .filter(Customer.id == bill.customer_id, Customer.shop_id == shop_id)
            .with_for_update()
            .first()
        )
        if customer:
            customer.outstanding_balance = max(
                Decimal("0.00"),
                _quantize(Decimal(str(customer.outstanding_balance or 0)) - applied),
            )
    log_audit("COLLECT_PAYMENT", "bill", bill.id, f"Collected {applied} via {method} on {bill.invoice_number}")
    db.session.commit()
    return success_response(bill.to_dict(include_items=True), message="Payment recorded")


@billing_bp.get("")
@auth_required
def list_bills():
    shop_id = current_shop_id()
    page = max(1, request.args.get("page", 1, type=int))
    per_page = min(100, max(1, request.args.get("per_page", 20, type=int)))
    search = (request.args.get("search") or "").strip()
    try:
        start_date = parse_date_str(request.args.get("start_date"), "start_date")
        end_date = parse_date_str(request.args.get("end_date"), "end_date")
    except ValueError as ex:
        return error_response(str(ex), 400)
    customer_id = request.args.get("customer_id", type=int)

    query = Bill.query.options(
        joinedload(Bill.customer),
        joinedload(Bill.user),
        selectinload(Bill.payments),
        selectinload(Bill.items),
    ).filter(Bill.shop_id == shop_id)
    if search:
        like = f"%{search}%"
        query = query.outerjoin(Customer).filter(
            or_(
                Bill.invoice_number.ilike(like),
                Customer.name.ilike(like),
                Customer.phone.ilike(like),
            )
        )
    if customer_id:
        query = query.filter(Bill.customer_id == customer_id)
    if start_date:
        query = query.filter(Bill.billed_at >= f"{start_date} 00:00:00")
    if end_date:
        query = query.filter(Bill.billed_at <= f"{end_date} 23:59:59")

    pagination = query.order_by(Bill.billed_at.desc(), Bill.id.desc()).paginate(
        page=page, per_page=per_page, error_out=False
    )
    return success_response(
        [b.to_dict() for b in pagination.items],
        meta={
            "page": page,
            "per_page": per_page,
            "total": pagination.total,
            "pages": pagination.pages,
        },
    )


@billing_bp.get("/<int:bill_id>")
@auth_required
def get_bill(bill_id):
    bill = Bill.query.filter_by(id=bill_id, shop_id=current_shop_id()).first()
    if not bill:
        return error_response("Bill not found", 404)
    return success_response(bill.to_dict(include_items=True))


@billing_bp.delete("/<int:bill_id>")
@role_required("admin")
def delete_bill(bill_id):
    shop_id = current_shop_id()
    bill = Bill.query.filter_by(id=bill_id, shop_id=shop_id).first()
    if not bill:
        return error_response("Bill not found", 404)

    try:
        product_ids = sorted({item.product_id for item in bill.items})
        locked = {}
        for pid in product_ids:
            p = db.session.query(Product).filter(Product.id == pid, Product.shop_id == shop_id).with_for_update().first()
            if p:
                locked[pid] = p

        for item in bill.items:
            p = locked.get(item.product_id)
            if p:
                prev_stock = p.quantity
                new_stock = prev_stock + item.quantity
                p.quantity = new_stock
                db.session.add(
                    InventoryTransaction(
                        shop_id=shop_id,
                        product_id=p.id,
                        user_id=g.current_user.id,
                        transaction_type="RETURN",
                        quantity_change=item.quantity,
                        previous_stock=prev_stock,
                        new_stock=new_stock,
                        reference_type="BILL_DELETE",
                        reference_id=bill.id,
                        reason=f"Restored stock from deleted bill {bill.invoice_number}",
                    )
                )

        Warranty.query.filter_by(bill_id=bill.id, shop_id=shop_id).delete()

        if bill.customer_id:
            customer = Customer.query.filter_by(id=bill.customer_id, shop_id=shop_id).first()
            if customer:
                new_total = Decimal(str(customer.total_purchases)) - Decimal(str(bill.total_amount))
                customer.total_purchases = max(Decimal("0.00"), _quantize(new_total))
                new_due = Decimal(str(customer.outstanding_balance or 0)) - Decimal(str(bill.outstanding_amount or 0))
                customer.outstanding_balance = max(Decimal("0.00"), _quantize(new_due))
                customer.loyalty_points = max(0, int(customer.loyalty_points or 0) - int(bill.loyalty_points_earned or 0))
                customer.visit_count = max(0, (customer.visit_count or 1) - 1)

        inv_no = bill.invoice_number
        log_audit("DELETE_BILL", "bill", bill.id, f"Deleted bill {inv_no} and restored stock")
        db.session.delete(bill)
        db.session.commit()
    except Exception:
        db.session.rollback()
        return error_response("Unable to delete bill right now. Please try again.", 500)

    return success_response(None, message=f"Bill {inv_no} deleted and stock restored")


@billing_bp.get("/<int:bill_id>/invoice")
@auth_required
def get_invoice(bill_id):
    shop_id = current_shop_id()
    bill = Bill.query.filter_by(id=bill_id, shop_id=shop_id).first()
    if not bill:
        return error_response("Bill not found", 404)

    settings = ShopSettings.query.filter_by(shop_id=shop_id).first()
    shop_dict = settings.to_dict() if settings else {"shop_name": "RetailPro Electricals", "currency_symbol": "₹"}
    bill_dict = bill.to_dict(include_items=True)

    fmt = (request.args.get("format") or "json").lower()
    if fmt == "pdf":
        pdf_bytes = build_invoice_pdf(bill_dict, shop_dict)
        return Response(
            pdf_bytes,
            mimetype="application/pdf",
            headers={"Content-Disposition": f"attachment; filename={bill.invoice_number}.pdf"},
        )

    return success_response({"bill": bill_dict, "shop": shop_dict})
