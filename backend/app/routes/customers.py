from decimal import Decimal
from flask import Blueprint, request
from sqlalchemy import or_
from sqlalchemy.orm import joinedload, selectinload
from ..extensions import db
from ..models import Bill, Customer, Warranty
from ..utils.auth import auth_required, current_shop_id, log_audit, role_required
from ..utils.responses import error_response, success_response, to_decimal

customers_bp = Blueprint("customers", __name__)


@customers_bp.get("")
@auth_required
def list_customers():
    shop_id = current_shop_id()
    search = (request.args.get("search") or "").strip()
    page = max(1, request.args.get("page", 1, type=int))
    per_page = min(100, max(1, request.args.get("per_page", 30, type=int)))

    query = Customer.query.filter(Customer.shop_id == shop_id, Customer.is_active.is_(True))
    if search:
        like = f"%{search}%"
        query = query.filter(
            or_(
                Customer.name.ilike(like),
                Customer.phone.ilike(like),
                Customer.email.ilike(like),
            )
        )

    pagination = query.order_by(Customer.name.asc()).paginate(
        page=page, per_page=per_page, error_out=False
    )
    return success_response(
        [c.to_dict() for c in pagination.items],
        meta={
            "page": page,
            "per_page": per_page,
            "total": pagination.total,
            "pages": pagination.pages,
        },
    )


@customers_bp.get("/<int:customer_id>")
@auth_required
def get_customer(customer_id):
    shop_id = current_shop_id()
    customer = Customer.query.filter_by(id=customer_id, shop_id=shop_id).first()
    if not customer or not customer.is_active:
        return error_response("Customer not found", 404)

    bills = (
        Bill.query.options(
            joinedload(Bill.customer),
            joinedload(Bill.user),
            selectinload(Bill.payments),
            selectinload(Bill.items),
        )
        .filter_by(shop_id=shop_id, customer_id=customer.id)
        .order_by(Bill.billed_at.desc())
        .limit(50)
        .all()
    )
    warranties = (
        Warranty.query.options(joinedload(Warranty.bill), joinedload(Warranty.customer))
        .filter_by(shop_id=shop_id, customer_id=customer.id)
        .order_by(Warranty.expiry_date.asc())
        .limit(50)
        .all()
    )
    data = customer.to_dict()
    data["invoices"] = [b.to_dict() for b in bills]
    data["warranties"] = [w.to_dict() for w in warranties]
    return success_response(data)


@customers_bp.post("")
@auth_required
def create_customer():
    shop_id = current_shop_id()
    data = request.get_json(silent=True) or {}
    client_request_id = (data.get("client_request_id") or "").strip() or None
    if client_request_id:
        existing_req = Customer.query.filter_by(client_request_id=client_request_id, shop_id=shop_id).first()
        if existing_req:
            return success_response(existing_req.to_dict(), message="Customer already synced", status_code=200)

    name = (data.get("name") or "").strip()
    phone = (data.get("phone") or "").strip()
    if not name or not phone:
        return error_response("Customer name and phone number are required", 400)

    existing = Customer.query.filter_by(shop_id=shop_id, phone=phone).first()
    if existing:
        if existing.is_active:
            return error_response(f"Customer with phone '{phone}' already exists", 409)
        existing.is_active = True
        existing.name = name
        existing.email = (data.get("email") or "").strip() or None
        existing.address = (data.get("address") or "").strip() or None
        log_audit("RESTORE_CUSTOMER", "customer", existing.id, f"Reactivated customer {name}")
        db.session.commit()
        return success_response(existing.to_dict(), message="Customer added", status_code=201)

    customer = Customer(
        shop_id=shop_id,
        name=name,
        phone=phone,
        email=(data.get("email") or "").strip() or None,
        address=(data.get("address") or "").strip() or None,
        client_request_id=client_request_id,
    )
    db.session.add(customer)
    db.session.flush()
    log_audit("CREATE_CUSTOMER", "customer", customer.id, f"Created customer {name}")
    db.session.commit()
    return success_response(customer.to_dict(), message="Customer created successfully", status_code=201)


@customers_bp.put("/<int:customer_id>")
@auth_required
def update_customer(customer_id):
    shop_id = current_shop_id()
    customer = Customer.query.filter_by(id=customer_id, shop_id=shop_id).first()
    if not customer or not customer.is_active:
        return error_response("Customer not found", 404)

    data = request.get_json(silent=True) or {}
    expected_updated_at = (data.get("expected_updated_at") or "").strip()
    if expected_updated_at and customer.updated_at and customer.updated_at.isoformat() != expected_updated_at:
        return error_response(
            "Conflict: customer record was updated on the server since your last sync.",
            409,
        )

    if "name" in data:
        name = (data["name"] or "").strip()
        if not name:
            return error_response("Customer name cannot be empty", 400)
        customer.name = name
    if "phone" in data:
        phone = (data["phone"] or "").strip()
        if not phone:
            return error_response("Phone number cannot be empty", 400)
        existing = Customer.query.filter_by(shop_id=shop_id, phone=phone).first()
        if existing and existing.id != customer.id:
            return error_response(f"Phone '{phone}' belongs to another customer", 409)
        customer.phone = phone
    if "email" in data:
        customer.email = (data["email"] or "").strip() or None
    if "address" in data:
        customer.address = (data["address"] or "").strip() or None

    log_audit("UPDATE_CUSTOMER", "customer", customer.id, f"Updated customer {customer.name}")
    db.session.commit()
    return success_response(customer.to_dict(), message="Customer updated successfully")


@customers_bp.post("/<int:customer_id>/settle")
@auth_required
def settle_customer_balance(customer_id):
    shop_id = current_shop_id()
    customer = (
        db.session.query(Customer)
        .filter(Customer.id == customer_id, Customer.shop_id == shop_id, Customer.is_active.is_(True))
        .with_for_update()
        .first()
    )
    if not customer:
        return error_response("Customer not found", 404)

    data = request.get_json(silent=True) or {}
    try:
        amount = to_decimal(data.get("amount", 0))
    except ValueError as ex:
        return error_response(str(ex), 400)
    if amount <= 0:
        return error_response("Settlement amount must be greater than zero", 400)

    current_due = Decimal(str(customer.outstanding_balance or 0))
    if current_due <= Decimal("0.00"):
        return error_response("Customer has no outstanding balance", 400)
    paid = min(current_due, amount)
    customer.outstanding_balance = (current_due - paid).quantize(Decimal("0.01"))
    log_audit("SETTLE_CUSTOMER_DUE", "customer", customer.id, f"Settled {paid} for {customer.name}")
    db.session.commit()
    return success_response(customer.to_dict(), message=f"Settled ₹{paid} from due balance")


@customers_bp.delete("/<int:customer_id>")
@role_required("admin")
def delete_customer(customer_id):
    customer = Customer.query.filter_by(id=customer_id, shop_id=current_shop_id()).first()
    if not customer or not customer.is_active:
        return error_response("Customer not found", 404)

    customer.is_active = False
    log_audit("DELETE_CUSTOMER", "customer", customer.id, f"Archived customer {customer.name}")
    db.session.commit()
    return success_response(None, message="Customer deleted successfully")
