from decimal import Decimal
from flask import Blueprint, request
from sqlalchemy import func, or_
from ..extensions import db
from ..models import Product, Purchase, Supplier
from ..utils.auth import auth_required, current_shop_id, log_audit, role_required
from ..utils.responses import error_response, success_response, to_decimal

suppliers_bp = Blueprint("suppliers", __name__)


@suppliers_bp.get("")
@auth_required
def list_suppliers():
    shop_id = current_shop_id()
    page = request.args.get("page", type=int)
    per_page = min(100, max(1, request.args.get("per_page", 50, type=int)))
    search = (request.args.get("search") or "").strip()
    query = Supplier.query.filter(Supplier.shop_id == shop_id, Supplier.is_active.is_(True))
    if search:
        like = f"%{search}%"
        query = query.filter(
            or_(
                Supplier.name.ilike(like),
                Supplier.contact_person.ilike(like),
                Supplier.phone.ilike(like),
            )
        )
    ordered = query.order_by(Supplier.name.asc())
    meta = None
    if page is not None:
        pagination = ordered.paginate(page=max(1, page), per_page=per_page, error_out=False)
        suppliers = pagination.items
        meta = {"page": max(1, page), "per_page": per_page, "total": pagination.total, "pages": pagination.pages}
    else:
        suppliers = ordered.all()

    supplier_ids = [s.id for s in suppliers]
    purchase_stats = {}
    product_counts = {}
    if supplier_ids:
        for row in (
            db.session.query(
                Purchase.supplier_id,
                func.count(Purchase.id).label("cnt"),
                func.coalesce(func.sum(Purchase.total_amount), 0).label("amt"),
            )
            .filter(Purchase.shop_id == shop_id, Purchase.supplier_id.in_(supplier_ids))
            .group_by(Purchase.supplier_id)
            .all()
        ):
            purchase_stats[row.supplier_id] = (int(row.cnt or 0), round(float(row.amt or 0), 2))
        for row in (
            db.session.query(Product.supplier_id, func.count(Product.id).label("cnt"))
            .filter(Product.shop_id == shop_id, Product.is_active.is_(True), Product.supplier_id.in_(supplier_ids))
            .group_by(Product.supplier_id)
            .all()
        ):
            product_counts[row.supplier_id] = int(row.cnt or 0)

    results = []
    for s in suppliers:
        item = s.to_dict()
        p_cnt, p_amt = purchase_stats.get(s.id, (0, 0.0))
        item["purchase_count"] = p_cnt
        item["total_supplied_amount"] = p_amt
        item["product_count"] = product_counts.get(s.id, 0)
        results.append(item)
    return success_response(results, meta=meta)


@suppliers_bp.get("/<int:supplier_id>")
@auth_required
def get_supplier(supplier_id):
    shop_id = current_shop_id()
    supplier = Supplier.query.filter_by(id=supplier_id, shop_id=shop_id).first()
    if not supplier or not supplier.is_active:
        return error_response("Supplier not found", 404)

    purchases = (
        Purchase.query.filter_by(shop_id=shop_id, supplier_id=supplier.id)
        .order_by(Purchase.purchase_date.desc())
        .limit(50)
        .all()
    )
    products = Product.query.filter_by(shop_id=shop_id, supplier_id=supplier.id, is_active=True).all()
    data = supplier.to_dict()
    data["purchase_count"] = len(purchases)
    data["total_supplied_amount"] = round(sum(float(p.total_amount) for p in purchases), 2)
    data["purchases"] = [p.to_dict(include_items=True) for p in purchases]
    data["products"] = [p.to_dict() for p in products]
    return success_response(data)


@suppliers_bp.post("")
@role_required("admin")
def create_supplier():
    shop_id = current_shop_id()
    data = request.get_json(silent=True) or {}
    client_request_id = (data.get("client_request_id") or "").strip() or None
    if client_request_id:
        existing_req = Supplier.query.filter_by(client_request_id=client_request_id, shop_id=shop_id).first()
        if existing_req:
            return success_response(existing_req.to_dict(), message="Supplier already synced", status_code=200)

    name = (data.get("name") or "").strip()
    phone = (data.get("phone") or "").strip()
    if not name or not phone:
        return error_response("Supplier name and phone are required", 400)

    supplier = Supplier(
        shop_id=shop_id,
        name=name,
        contact_person=(data.get("contact_person") or "").strip() or None,
        phone=phone,
        email=(data.get("email") or "").strip() or None,
        address=(data.get("address") or "").strip() or None,
        gstin=(data.get("gstin") or "").strip() or None,
        client_request_id=client_request_id,
    )
    db.session.add(supplier)
    db.session.flush()
    log_audit("CREATE_SUPPLIER", "supplier", supplier.id, f"Created supplier {name}")
    db.session.commit()
    return success_response(supplier.to_dict(), message="Supplier created successfully", status_code=201)


@suppliers_bp.put("/<int:supplier_id>")
@role_required("admin")
def update_supplier(supplier_id):
    supplier = Supplier.query.filter_by(id=supplier_id, shop_id=current_shop_id()).first()
    if not supplier or not supplier.is_active:
        return error_response("Supplier not found", 404)

    data = request.get_json(silent=True) or {}
    expected_updated_at = (data.get("expected_updated_at") or "").strip()
    if expected_updated_at and supplier.updated_at and supplier.updated_at.isoformat() != expected_updated_at:
        return error_response(
            "Conflict: supplier record was updated on the server since your last sync.",
            409,
        )

    if "name" in data:
        name = (data["name"] or "").strip()
        if not name:
            return error_response("Supplier name cannot be empty", 400)
        supplier.name = name
    if "phone" in data:
        phone = (data["phone"] or "").strip()
        if not phone:
            return error_response("Phone cannot be empty", 400)
        supplier.phone = phone
    if "contact_person" in data:
        supplier.contact_person = (data["contact_person"] or "").strip() or None
    if "email" in data:
        supplier.email = (data["email"] or "").strip() or None
    if "address" in data:
        supplier.address = (data["address"] or "").strip() or None
    if "gstin" in data:
        supplier.gstin = (data["gstin"] or "").strip() or None

    log_audit("UPDATE_SUPPLIER", "supplier", supplier.id, f"Updated supplier {supplier.name}")
    db.session.commit()
    return success_response(supplier.to_dict(), message="Supplier updated successfully")


@suppliers_bp.post("/<int:supplier_id>/settle")
@role_required("admin")
def settle_supplier_balance(supplier_id):
    supplier = (
        db.session.query(Supplier)
        .filter(Supplier.id == supplier_id, Supplier.shop_id == current_shop_id(), Supplier.is_active.is_(True))
        .with_for_update()
        .first()
    )
    if not supplier:
        return error_response("Supplier not found", 404)
    data = request.get_json(silent=True) or {}
    try:
        amount = to_decimal(data.get("amount", 0))
    except ValueError as ex:
        return error_response(str(ex), 400)
    if amount <= 0:
        return error_response("Amount must be greater than zero", 400)
    due = Decimal(str(supplier.outstanding_balance or 0))
    if due <= Decimal("0.00"):
        return error_response("No outstanding balance for this supplier", 400)
    paid = min(due, amount)
    supplier.outstanding_balance = (due - paid).quantize(Decimal("0.01"))
    log_audit("SETTLE_SUPPLIER_DUE", "supplier", supplier.id, f"Paid {paid} to supplier {supplier.name}")
    db.session.commit()
    return success_response(supplier.to_dict(), message=f"Paid ₹{paid} to supplier")


@suppliers_bp.delete("/<int:supplier_id>")
@role_required("admin")
def delete_supplier(supplier_id):
    supplier = Supplier.query.filter_by(id=supplier_id, shop_id=current_shop_id()).first()
    if not supplier or not supplier.is_active:
        return error_response("Supplier not found", 404)

    supplier.is_active = False
    log_audit("DELETE_SUPPLIER", "supplier", supplier.id, f"Archived supplier {supplier.name}")
    db.session.commit()
    return success_response(None, message="Supplier deleted successfully")
