import base64
import os
from flask import Blueprint, Response, current_app, g, request
from sqlalchemy import or_
from sqlalchemy.orm import joinedload
from ..extensions import db
from ..models import Category, InventoryTransaction, Product, Supplier
from ..utils.auth import auth_required, current_shop_id, log_audit, role_required
from ..utils.barcode_gen import generate_unique_ean13, generate_unique_sku
from ..utils.responses import error_response, parse_int_field, success_response, to_decimal
from ..utils.storage import storage_service, validate_image_bytes

products_bp = Blueprint("products", __name__)
categories_bp = Blueprint("categories", __name__)


def _legacy_upload_folder():
    return os.path.abspath(os.path.join(current_app.root_path, "..", "uploads", "products"))


@products_bp.post("/upload-image")
@role_required("admin")
def upload_product_image():
    shop_id = current_shop_id()
    raw = None
    if "image" in request.files:
        f = request.files["image"]
        if not f.filename:
            return error_response("No image file provided", 400)
        raw = f.read()
    else:
        data = request.get_json(silent=True) or {}
        b64 = (data.get("image_base64") or "").strip()
        if b64:
            if "," in b64:
                b64 = b64.split(",", 1)[1]
            try:
                raw = base64.b64decode(b64, validate=True)
            except Exception:
                return error_response("Invalid base64 image data", 400)

    if raw is None:
        return error_response("Provide an image file or base64 payload", 400)

    try:
        raw, ext, mime = validate_image_bytes(raw, max_bytes=5 * 1024 * 1024)
    except ValueError as ex:
        return error_response(str(ex), 400)

    file_key, _asset = storage_service.save_asset(
        shop_id=shop_id,
        asset_type="product_image",
        raw_bytes=raw,
        ext=ext,
        mime_type=mime,
        prefix="prod",
    )
    log_audit("UPLOAD_PRODUCT_IMAGE", "media_asset", None, f"Uploaded product image {file_key}")
    db.session.commit()
    return success_response({"image_url": f"products/images/{file_key}"}, message="Image uploaded", status_code=201)


@products_bp.get("/images/<path:filename>")
@auth_required
def serve_product_image(filename):
    found = storage_service.load_asset_bytes(
        shop_id=current_shop_id(),
        file_key=filename,
        legacy_disk_folder=_legacy_upload_folder(),
    )
    if not found:
        return error_response("Image not found", 404)
    raw_bytes, mime = found
    return Response(
        raw_bytes,
        mimetype=mime,
        headers={"Cache-Control": "private, max-age=86400"},
    )


@categories_bp.get("")
@auth_required
def list_categories():
    cats = Category.query.filter_by(shop_id=current_shop_id()).order_by(Category.name.asc()).all()
    return success_response([c.to_dict() for c in cats])


@categories_bp.post("")
@role_required("admin")
def create_category():
    shop_id = current_shop_id()
    data = request.get_json(silent=True) or {}
    name = (data.get("name") or "").strip()
    if not name:
        return error_response("Category name is required", 400)
    if Category.query.filter_by(shop_id=shop_id, name=name).first():
        return error_response("Category already exists", 409)
    cat = Category(shop_id=shop_id, name=name, description=(data.get("description") or "").strip() or None)
    db.session.add(cat)
    db.session.commit()
    return success_response(cat.to_dict(), message="Category created", status_code=201)


@products_bp.get("")
@auth_required
def list_products():
    shop_id = current_shop_id()
    page = max(1, request.args.get("page", 1, type=int))
    per_page = min(100, max(1, request.args.get("per_page", 20, type=int)))
    search = (request.args.get("search") or "").strip()
    category_id = request.args.get("category_id", type=int)
    low_stock = request.args.get("low_stock", "").lower() == "true"
    stock_status = (request.args.get("stock_status") or "").strip().upper()
    brand = (request.args.get("brand") or "").strip()
    sort_by = (request.args.get("sort_by") or "name_asc").strip().lower()
    include_inactive = request.args.get("include_inactive", "").lower() == "true"

    query = Product.query.options(
        joinedload(Product.category), joinedload(Product.supplier)
    ).filter(Product.shop_id == shop_id)
    if not include_inactive:
        query = query.filter(Product.is_active.is_(True))
    if search:
        like_term = f"%{search}%"
        query = query.filter(
            or_(
                Product.name.ilike(like_term),
                Product.barcode.ilike(like_term),
                Product.sku.ilike(like_term),
                Product.brand.ilike(like_term),
                Product.model_number.ilike(like_term),
                Product.serial_number.ilike(like_term),
            )
        )
    if category_id:
        query = query.filter(Product.category_id == category_id)
    if brand:
        query = query.filter(Product.brand.ilike(f"%{brand}%"))
    if low_stock or stock_status == "LOW_STOCK":
        query = query.filter(Product.quantity > 0, Product.quantity <= Product.low_stock_threshold)
    elif stock_status == "OUT_OF_STOCK":
        query = query.filter(Product.quantity <= 0)
    elif stock_status == "IN_STOCK":
        query = query.filter(Product.quantity > Product.low_stock_threshold)

    if sort_by == "price_asc":
        query = query.order_by(Product.selling_price.asc(), Product.name.asc())
    elif sort_by == "price_desc":
        query = query.order_by(Product.selling_price.desc(), Product.name.asc())
    elif sort_by == "stock_asc":
        query = query.order_by(Product.quantity.asc(), Product.name.asc())
    elif sort_by == "stock_desc":
        query = query.order_by(Product.quantity.desc(), Product.name.asc())
    else:
        query = query.order_by(Product.name.asc())

    pagination = query.paginate(page=page, per_page=per_page, error_out=False)
    return success_response(
        [p.to_dict() for p in pagination.items],
        meta={
            "page": page,
            "per_page": per_page,
            "total": pagination.total,
            "pages": pagination.pages,
        },
    )


@products_bp.get("/barcode/<string:barcode>")
@auth_required
def get_product_by_barcode(barcode):
    code = barcode.strip()
    product = Product.query.filter_by(shop_id=current_shop_id(), barcode=code, is_active=True).first()
    if not product:
        return error_response(f"No product found for barcode '{code}'", 404)
    return success_response(product.to_dict())


@products_bp.get("/<int:product_id>")
@auth_required
def get_product(product_id):
    product = Product.query.filter_by(id=product_id, shop_id=current_shop_id()).first()
    if not product or not product.is_active:
        return error_response("Product not found", 404)
    return success_response(product.to_dict())


@products_bp.post("")
@role_required("admin")
def create_product():
    shop_id = current_shop_id()
    data = request.get_json(silent=True) or {}
    client_request_id = (data.get("client_request_id") or "").strip() or None
    if client_request_id:
        existing_req = Product.query.filter_by(client_request_id=client_request_id, shop_id=shop_id).first()
        if existing_req:
            return success_response(existing_req.to_dict(), message="Product already synced", status_code=200)

    name = (data.get("name") or "").strip()
    if not name:
        return error_response("Product name is required", 400)

    try:
        purchase_price = to_decimal(data.get("purchase_price", 0))
        selling_price = to_decimal(data.get("selling_price", 0))
        gst_percent = to_decimal(data.get("gst_percent", 0))
    except ValueError as ex:
        return error_response(str(ex), 400)

    if purchase_price < 0 or selling_price < 0 or gst_percent < 0:
        return error_response("Prices and GST percentage cannot be negative", 400)

    try:
        quantity = parse_int_field(data.get("quantity", 0), "quantity", default=0)
        low_stock_threshold = parse_int_field(data.get("low_stock_threshold", 5), "low_stock_threshold", default=5)
        warranty_months = max(0, parse_int_field(data.get("warranty_months", 0), "warranty_months", default=0))
    except ValueError as ex:
        return error_response(str(ex), 400)
    if quantity < 0 or low_stock_threshold < 0:
        return error_response("Quantity and threshold cannot be negative", 400)

    barcode = (data.get("barcode") or "").strip()
    if barcode:
        if Product.query.filter_by(shop_id=shop_id, barcode=barcode).first():
            return error_response(f"Barcode '{barcode}' already exists", 409)
    else:
        barcode = generate_unique_ean13(shop_id=shop_id)

    sku = (data.get("sku") or "").strip()
    if sku:
        if Product.query.filter_by(shop_id=shop_id, sku=sku).first():
            return error_response(f"SKU '{sku}' already exists", 409)
    else:
        sku = generate_unique_sku(shop_id=shop_id)

    category_id = data.get("category_id")
    if category_id is not None and not Category.query.filter_by(id=category_id, shop_id=shop_id).first():
        return error_response("Selected category does not exist", 400)

    supplier_id = data.get("supplier_id")
    if supplier_id is not None and not Supplier.query.filter_by(id=supplier_id, shop_id=shop_id).first():
        return error_response("Selected supplier does not exist", 400)

    product = Product(
        shop_id=shop_id,
        sku=sku,
        barcode=barcode,
        name=name,
        brand=(data.get("brand") or "").strip() or None,
        model_number=(data.get("model_number") or "").strip() or None,
        product_type=(data.get("product_type") or "").strip() or None,
        description=(data.get("description") or "").strip() or None,
        voltage=(data.get("voltage") or "").strip() or None,
        wattage=(data.get("wattage") or "").strip() or None,
        warranty_months=warranty_months,
        serial_number=(data.get("serial_number") or "").strip() or None,
        category_id=category_id,
        supplier_id=supplier_id,
        purchase_price=purchase_price,
        selling_price=selling_price,
        gst_percent=gst_percent,
        quantity=quantity,
        low_stock_threshold=low_stock_threshold,
        unit=(data.get("unit") or "pcs").strip() or "pcs",
        image_url=(data.get("image_url") or "").strip() or None,
        client_request_id=client_request_id,
        is_active=True,
    )
    db.session.add(product)
    db.session.flush()

    if quantity > 0:
        db.session.add(
            InventoryTransaction(
                shop_id=shop_id,
                product_id=product.id,
                user_id=g.current_user.id,
                transaction_type="STOCK_IN",
                quantity_change=quantity,
                previous_stock=0,
                new_stock=quantity,
                reference_type="PRODUCT_INIT",
                reference_id=product.id,
                reason="Initial opening stock",
            )
        )

    log_audit("CREATE_PRODUCT", "product", product.id, f"Created product {product.name} ({product.barcode})")
    db.session.commit()

    return success_response(product.to_dict(), message="Product created successfully", status_code=201)


@products_bp.put("/<int:product_id>")
@role_required("admin")
def update_product(product_id):
    shop_id = current_shop_id()
    product = (
        db.session.query(Product)
        .filter(Product.id == product_id, Product.shop_id == shop_id)
        .with_for_update()
        .first()
    )
    if not product or not product.is_active:
        return error_response("Product not found", 404)

    data = request.get_json(silent=True) or {}
    expected_updated_at = (data.get("expected_updated_at") or "").strip()
    if expected_updated_at and product.updated_at:
        current_iso = product.updated_at.isoformat()
        if current_iso != expected_updated_at:
            return error_response(
                "Conflict: product was updated on the server since your last sync. Refresh and retry.",
                409,
            )

    if "name" in data:
        name = (data["name"] or "").strip()
        if not name:
            return error_response("Product name cannot be empty", 400)
        product.name = name

    if "barcode" in data and data["barcode"]:
        new_barcode = data["barcode"].strip()
        existing = Product.query.filter_by(shop_id=shop_id, barcode=new_barcode).first()
        if existing and existing.id != product.id:
            return error_response(f"Barcode '{new_barcode}' already exists", 409)
        product.barcode = new_barcode

    for spec_field in ["brand", "model_number", "product_type", "description", "voltage", "wattage", "serial_number"]:
        if spec_field in data:
            setattr(product, spec_field, (data[spec_field] or "").strip() or None)
    if "warranty_months" in data and data["warranty_months"] is not None:
        try:
            product.warranty_months = max(0, parse_int_field(data["warranty_months"], "warranty_months", default=0))
        except ValueError as ex:
            return error_response(str(ex), 400)

    try:
        if "purchase_price" in data:
            val = to_decimal(data["purchase_price"])
            if val < 0:
                return error_response("Purchase price cannot be negative", 400)
            product.purchase_price = val
        if "selling_price" in data:
            val = to_decimal(data["selling_price"])
            if val < 0:
                return error_response("Selling price cannot be negative", 400)
            product.selling_price = val
        if "gst_percent" in data:
            val = to_decimal(data["gst_percent"])
            if val < 0:
                return error_response("GST percentage cannot be negative", 400)
            product.gst_percent = val
    except ValueError as ex:
        return error_response(str(ex), 400)

    if "low_stock_threshold" in data:
        try:
            thresh = parse_int_field(data["low_stock_threshold"], "low_stock_threshold")
        except ValueError as ex:
            return error_response(str(ex), 400)
        if thresh < 0:
            return error_response("Low-stock threshold cannot be negative", 400)
        product.low_stock_threshold = thresh

    if "category_id" in data:
        cid = data["category_id"]
        if cid is not None and not Category.query.filter_by(id=cid, shop_id=shop_id).first():
            return error_response("Invalid category_id", 400)
        product.category_id = cid

    if "supplier_id" in data:
        sid = data["supplier_id"]
        if sid is not None and not Supplier.query.filter_by(id=sid, shop_id=shop_id).first():
            return error_response("Invalid supplier_id", 400)
        product.supplier_id = sid

    if "unit" in data and data["unit"]:
        product.unit = data["unit"].strip()
    if "image_url" in data:
        product.image_url = (data["image_url"] or "").strip() or None

    # Allow increasing or updating product stock cleanly with inventory ledger audit
    add_stock_raw = data.get("add_stock")
    if add_stock_raw is not None and str(add_stock_raw).strip() != "":
        try:
            add_stock = int(add_stock_raw)
        except (TypeError, ValueError):
            return error_response("add_stock must be a whole number", 400)
        if add_stock < 0:
            return error_response("add_stock cannot be negative", 400)
        if add_stock > 0:
            prev_stock = product.quantity
            new_stock = prev_stock + add_stock
            product.quantity = new_stock
            db.session.add(
                InventoryTransaction(
                    shop_id=shop_id,
                    product_id=product.id,
                    user_id=g.current_user.id,
                    transaction_type="STOCK_IN",
                    quantity_change=add_stock,
                    previous_stock=prev_stock,
                    new_stock=new_stock,
                    reference_type="PRODUCT_EDIT",
                    reference_id=product.id,
                    reason=(data.get("stock_reason") or "Stock increased from product update").strip(),
                )
            )
    elif "quantity" in data and data["quantity"] is not None:
        try:
            new_qty = int(data["quantity"])
        except (TypeError, ValueError):
            return error_response("Quantity must be a whole number", 400)
        if new_qty < 0:
            return error_response("Quantity cannot be negative", 400)
        if new_qty != product.quantity:
            prev_stock = product.quantity
            delta = new_qty - prev_stock
            product.quantity = new_qty
            db.session.add(
                InventoryTransaction(
                    shop_id=shop_id,
                    product_id=product.id,
                    user_id=g.current_user.id,
                    transaction_type="ADJUSTMENT_ADD" if delta > 0 else "ADJUSTMENT_SUB",
                    quantity_change=delta,
                    previous_stock=prev_stock,
                    new_stock=new_qty,
                    reference_type="PRODUCT_EDIT",
                    reference_id=product.id,
                    reason=(data.get("stock_reason") or "Stock updated from product edit").strip(),
                )
            )

    log_audit("UPDATE_PRODUCT", "product", product.id, f"Updated product {product.name}")
    db.session.commit()
    return success_response(product.to_dict(), message="Product updated successfully")


@products_bp.delete("/<int:product_id>")
@role_required("admin")
def delete_product(product_id):
    product = Product.query.filter_by(id=product_id, shop_id=current_shop_id()).first()
    if not product or not product.is_active:
        return error_response("Product not found", 404)

    product.is_active = False
    log_audit("DELETE_PRODUCT", "product", product.id, f"Archived product {product.name}")
    db.session.commit()
    return success_response(None, message="Product deleted successfully")
