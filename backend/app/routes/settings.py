import base64
import os
from flask import Blueprint, Response, current_app, request
from sqlalchemy import text
from sqlalchemy.orm import joinedload
from ..extensions import db
from ..models import AuditLog, Category, Customer, Product, ShopSettings, Supplier
from ..utils.auth import auth_required, current_shop_id, log_audit, role_required
from ..utils.responses import error_response, success_response, to_decimal
from ..utils.storage import storage_service, validate_image_bytes

settings_bp = Blueprint("settings", __name__)
health_bp = Blueprint("health", __name__)


def _legacy_qr_folder():
    return os.path.abspath(os.path.join(current_app.root_path, "..", "uploads", "qr"))


@settings_bp.post("/upload-qr")
@role_required("admin")
def upload_payment_qr():
    shop_id = current_shop_id()
    raw = None
    if "image" in request.files:
        f = request.files["image"]
        if not f.filename:
            return error_response("No QR image provided", 400)
        raw = f.read()
    else:
        data = request.get_json(silent=True) or {}
        b64 = (data.get("image_base64") or "").strip()
        if not b64:
            return error_response("Provide QR image file or base64", 400)
        if "," in b64:
            b64 = b64.split(",", 1)[1]
        try:
            raw = base64.b64decode(b64, validate=True)
        except Exception:
            return error_response("Invalid base64 image", 400)

    try:
        raw, ext, mime = validate_image_bytes(raw, max_bytes=5 * 1024 * 1024)
    except ValueError as ex:
        return error_response(str(ex), 400)

    filename, _asset = storage_service.save_asset(
        shop_id=shop_id,
        asset_type="payment_qr",
        raw_bytes=raw,
        ext=ext,
        mime_type=mime,
        prefix="qr",
    )
    qr_url = f"settings/qr/{filename}"
    settings = ShopSettings.query.filter_by(shop_id=shop_id).first()
    if not settings:
        settings = ShopSettings(shop_id=shop_id, shop_name="RetailPro Electricals")
        db.session.add(settings)
    settings.payment_qr_url = qr_url
    log_audit("UPLOAD_PAYMENT_QR", "shop_settings", settings.id, f"Updated payment QR {qr_url}")
    db.session.commit()
    return success_response({"payment_qr_url": qr_url}, message="Payment QR uploaded", status_code=201)


@settings_bp.get("/qr/<path:filename>")
@auth_required
def serve_payment_qr(filename):
    found = storage_service.load_asset_bytes(
        shop_id=current_shop_id(),
        file_key=filename,
        legacy_disk_folder=_legacy_qr_folder(),
    )
    if not found:
        return error_response("Payment QR not found", 404)
    raw_bytes, mime = found
    return Response(
        raw_bytes,
        mimetype=mime,
        headers={"Cache-Control": "private, max-age=86400"},
    )


@settings_bp.post("/upload-logo")
@role_required("admin")
def upload_shop_logo():
    shop_id = current_shop_id()
    raw = None
    if "image" in request.files:
        f = request.files["image"]
        if not f.filename:
            return error_response("No logo image provided", 400)
        raw = f.read()
    else:
        data = request.get_json(silent=True) or {}
        b64 = (data.get("image_base64") or "").strip()
        if not b64:
            return error_response("Provide logo image file or base64", 400)
        if "," in b64:
            b64 = b64.split(",", 1)[1]
        try:
            raw = base64.b64decode(b64, validate=True)
        except Exception:
            return error_response("Invalid base64 image", 400)

    try:
        raw, ext, mime = validate_image_bytes(raw, max_bytes=2 * 1024 * 1024)
    except ValueError as ex:
        return error_response(str(ex), 400)

    filename, _asset = storage_service.save_asset(
        shop_id=shop_id,
        asset_type="shop_logo",
        raw_bytes=raw,
        ext=ext,
        mime_type=mime,
        prefix="logo",
    )
    logo_url = f"settings/logo/{filename}"
    settings = ShopSettings.query.filter_by(shop_id=shop_id).first()
    if not settings:
        settings = ShopSettings(shop_id=shop_id, shop_name="RetailPro Electricals")
        db.session.add(settings)
    settings.logo_url = logo_url
    settings.logo_base64 = None
    log_audit("UPLOAD_SHOP_LOGO", "shop_settings", settings.id, f"Updated shop logo {logo_url}")
    db.session.commit()
    return success_response({"logo_url": logo_url}, message="Shop logo uploaded", status_code=201)


@settings_bp.get("/logo/<path:filename>")
@auth_required
def serve_shop_logo(filename):
    found = storage_service.load_asset_bytes(shop_id=current_shop_id(), file_key=filename)
    if not found:
        return error_response("Logo not found", 404)
    raw_bytes, mime = found
    return Response(
        raw_bytes,
        mimetype=mime,
        headers={"Cache-Control": "private, max-age=86400"},
    )


@health_bp.get("/health")
def health_check():
    try:
        db.session.execute(text("SELECT 1"))
        return success_response({"status": "healthy", "database": "connected"})
    except Exception:
        current_app.logger.exception("Health check database failure")
        return error_response("Service temporarily unavailable", 503)


@settings_bp.get("")
@auth_required
def get_settings():
    shop_id = current_shop_id()
    settings = ShopSettings.query.filter_by(shop_id=shop_id).first()
    if not settings:
        settings = ShopSettings(shop_id=shop_id, shop_name="RetailPro Electricals")
        db.session.add(settings)
        db.session.commit()
    return success_response(settings.to_dict())


@settings_bp.put("")
@role_required("admin")
def update_settings():
    shop_id = current_shop_id()
    settings = ShopSettings.query.filter_by(shop_id=shop_id).first()
    if not settings:
        settings = ShopSettings(shop_id=shop_id)
        db.session.add(settings)

    data = request.get_json(silent=True) or {}
    for field in [
        "shop_name",
        "tagline",
        "address",
        "phone",
        "email",
        "gstin",
        "invoice_prefix",
        "currency_symbol",
        "currency_code",
        "receipt_footer",
        "upi_id",
        "payment_qr_url",
        "logo_url",
        "printer_name",
    ]:
        if field in data:
            val = data[field]
            if field == "shop_name" and not (val or "").strip():
                return error_response("Shop name cannot be empty", 400)
            setattr(settings, field, val.strip() if isinstance(val, str) else val)

    # Offload any submitted logo_base64 payload into object storage instead of saving blobs in SQL
    if "logo_base64" in data:
        b64 = (data.get("logo_base64") or "").strip()
        if not b64:
            settings.logo_base64 = None
            settings.logo_url = None
        else:
            if "," in b64:
                b64 = b64.split(",", 1)[1]
            try:
                raw_logo = base64.b64decode(b64, validate=True)
                raw_logo, ext, mime = validate_image_bytes(raw_logo, max_bytes=2 * 1024 * 1024)
            except Exception as ex:
                return error_response(f"Invalid logo image: {ex}", 400)
            filename, _asset = storage_service.save_asset(
                shop_id=shop_id,
                asset_type="shop_logo",
                raw_bytes=raw_logo,
                ext=ext,
                mime_type=mime,
                prefix="logo",
            )
            settings.logo_url = f"settings/logo/{filename}"
            settings.logo_base64 = None

    if "printer_width_mm" in data and data["printer_width_mm"] in (58, 80, "58", "80"):
        settings.printer_width_mm = int(data["printer_width_mm"])

    if "default_gst_percent" in data:
        try:
            gst = to_decimal(data["default_gst_percent"])
            if gst < 0 or gst > 100:
                return error_response("Default GST must be between 0 and 100", 400)
            settings.default_gst_percent = gst
        except ValueError as ex:
            return error_response(str(ex), 400)

    if "low_stock_alerts_enabled" in data:
        settings.low_stock_alerts_enabled = bool(data["low_stock_alerts_enabled"])

    log_audit("UPDATE_SETTINGS", "shop_settings", settings.id, "Updated shop configuration")
    db.session.commit()
    return success_response(settings.to_dict(), message="Settings updated successfully")


@settings_bp.get("/audit-logs")
@role_required("admin")
def list_audit_logs():
    shop_id = current_shop_id()
    page = max(1, request.args.get("page", 1, type=int))
    per_page = min(100, max(1, request.args.get("per_page", 50, type=int)))
    pagination = (
        AuditLog.query.options(joinedload(AuditLog.user))
        .filter_by(shop_id=shop_id)
        .order_by(AuditLog.created_at.desc(), AuditLog.id.desc())
        .paginate(page=page, per_page=per_page, error_out=False)
    )
    return success_response(
        [a.to_dict() for a in pagination.items],
        meta={"page": page, "per_page": per_page, "total": pagination.total, "pages": pagination.pages},
    )


@settings_bp.get("/backup")
@role_required("admin")
def backup_data():
    shop_id = current_shop_id()
    settings = ShopSettings.query.filter_by(shop_id=shop_id).first()
    payload = {
        "shop_settings": settings.to_dict() if settings else None,
        "categories": [c.to_dict() for c in Category.query.filter_by(shop_id=shop_id).all()],
        "suppliers": [s.to_dict() for s in Supplier.query.filter_by(shop_id=shop_id).all()],
        "products": [p.to_dict() for p in Product.query.filter_by(shop_id=shop_id).all()],
        "customers": [c.to_dict() for c in Customer.query.filter_by(shop_id=shop_id).all()],
    }
    log_audit("BACKUP_DATA", "shop_settings", shop_id, "Generated data backup")
    db.session.commit()
    return success_response(payload, message="Backup exported")


@settings_bp.post("/restore")
@role_required("admin")
def restore_data():
    shop_id = current_shop_id()
    data = request.get_json(silent=True) or {}
    if not isinstance(data, dict):
        return error_response("Invalid backup payload", 400)

    restored = {"categories": 0, "settings_updated": False}
    if data.get("shop_settings") and isinstance(data["shop_settings"], dict):
        sdata = data["shop_settings"]
        settings = ShopSettings.query.filter_by(shop_id=shop_id).first() or ShopSettings(shop_id=shop_id)
        if not settings.id:
            db.session.add(settings)
        for key in ["shop_name", "tagline", "address", "phone", "email", "gstin", "invoice_prefix", "currency_symbol", "currency_code", "receipt_footer"]:
            if key in sdata and sdata[key] is not None:
                setattr(settings, key, sdata[key])
        restored["settings_updated"] = True

    for cat in data.get("categories") or []:
        name = (cat.get("name") or "").strip()
        if name and not Category.query.filter_by(shop_id=shop_id, name=name).first():
            db.session.add(Category(shop_id=shop_id, name=name, description=cat.get("description")))
            restored["categories"] += 1

    log_audit("RESTORE_DATA", "shop_settings", shop_id, f"Restored backup: {restored}")
    db.session.commit()
    return success_response(restored, message="Backup restored successfully")
