import jwt
from flask import Blueprint, g, request
from ..extensions import db
from ..models import Role, Shop, ShopSettings, User, UserRole
from ..utils.auth import (
    auth_required,
    create_token_pair,
    current_shop_id,
    decode_token,
    is_token_revoked,
    log_audit,
    revoke_token_payload,
    role_required,
)
from ..utils.passwords import hash_password, verify_password
from ..utils.rate_limit import rate_limit
from ..utils.responses import error_response, success_response

auth_bp = Blueprint("auth", __name__)
users_bp = Blueprint("users", __name__)


@auth_bp.get("/setup-status")
def setup_status():
    return success_response({"needs_setup": User.query.count() == 0})


@auth_bp.post("/setup-admin")
def setup_first_admin():
    """Creates the very first Owner/Admin account on a brand-new database."""
    if User.query.count() > 0:
        return error_response(
            "Shop owner account already exists. Use Shop Registration to create a separate shop or sign in.",
            403,
        )

    data = request.get_json(silent=True) or {}
    username = (data.get("username") or "").strip()
    full_name = (data.get("full_name") or "").strip() or username
    password = data.get("password") or ""
    email = (data.get("email") or "").strip() or None
    phone = (data.get("phone") or "").strip() or None
    shop_name = (data.get("shop_name") or "").strip() or "RetailPro Electricals"

    if not username or len(password) < 6:
        return error_response("Username and password (minimum 6 characters) are required", 400)

    shop = Shop.query.filter_by(id=1).first()
    if not shop:
        shop = Shop(id=1, name=shop_name, owner_name=full_name, phone=phone, email=email)
        db.session.add(shop)
        db.session.flush()
    else:
        shop.name = shop_name
        shop.owner_name = full_name

    from .. import seed_shop_defaults

    seed_shop_defaults(shop)
    settings = ShopSettings.query.filter_by(shop_id=shop.id).first()
    if settings:
        settings.shop_name = shop_name

    admin_role = Role.query.filter_by(name="admin").first()
    user = User(
        shop_id=shop.id,
        role_id=admin_role.id,
        username=username,
        full_name=full_name,
        email=email,
        phone=phone,
        password_hash=hash_password(password),
        is_active=True,
    )
    db.session.add(user)
    db.session.flush()
    db.session.add(UserRole(user_id=user.id, role_id=admin_role.id))
    log_audit("SETUP_ADMIN", "user", user.id, f"Initialized first owner {username}", user_id=user.id, shop_id=shop.id)
    db.session.commit()

    tokens = create_token_pair(user)
    return success_response(
        {**tokens, "user": user.to_dict()},
        message="Shop Owner account created successfully",
        status_code=201,
    )


@auth_bp.post("/register-shop")
@rate_limit(5, 60, scope="auth_register_shop")
def register_shop():
    """Register a brand-new isolated electrical shop + Admin user (multi-tenant onboarding)."""
    data = request.get_json(silent=True) or {}
    shop_name = (data.get("shop_name") or "").strip()
    username = (data.get("username") or "").strip()
    full_name = (data.get("full_name") or "").strip() or username
    password = data.get("password") or ""
    email = (data.get("email") or "").strip() or None
    phone = (data.get("phone") or "").strip() or None

    if not shop_name or not username or len(password) < 6:
        return error_response("Shop name, username, and password (6+ characters) are required", 400)
    if User.query.filter_by(username=username).first():
        return error_response("Username is already taken", 409)
    if email and User.query.filter_by(email=email).first():
        return error_response("Email is already registered", 409)

    from .. import seed_shop_defaults

    shop = Shop(name=shop_name, owner_name=full_name, phone=phone, email=email)
    db.session.add(shop)
    db.session.flush()
    seed_shop_defaults(shop)

    admin_role = Role.query.filter_by(name="admin").first()
    user = User(
        shop_id=shop.id,
        role_id=admin_role.id,
        username=username,
        full_name=full_name,
        email=email,
        phone=phone,
        password_hash=hash_password(password),
        is_active=True,
    )
    db.session.add(user)
    db.session.flush()
    db.session.add(UserRole(user_id=user.id, role_id=admin_role.id))
    log_audit("REGISTER_SHOP", "shop", shop.id, f"Registered shop {shop_name}", user_id=user.id, shop_id=shop.id)
    db.session.commit()

    tokens = create_token_pair(user)
    return success_response(
        {**tokens, "user": user.to_dict(), "shop": shop.to_dict()},
        message="Shop registered successfully",
        status_code=201,
    )


@auth_bp.post("/login")
@rate_limit(10, 60, scope="auth_login")
def login():
    data = request.get_json(silent=True) or {}
    username = (data.get("username") or "").strip()
    password = data.get("password") or ""

    if not username or not password:
        return error_response("Username and password are required", 400)

    user = User.query.filter((User.username == username) | (User.email == username)).first()
    if not user:
        return error_response("Invalid username or password", 401)

    valid_pw, needs_rehash = verify_password(user.password_hash, password)
    if not valid_pw:
        log_audit("LOGIN_FAILED", "user", user.id, f"Failed login attempt for {username}", user_id=user.id, shop_id=user.shop_id)
        db.session.commit()
        return error_response("Invalid username or password", 401)

    if not user.is_active:
        return error_response("Your account has been deactivated. Contact administrator.", 403)

    if needs_rehash:
        user.password_hash = hash_password(password)

    tokens = create_token_pair(user)
    log_audit("LOGIN", "user", user.id, f"User {user.username} logged in", user_id=user.id, shop_id=user.shop_id)
    db.session.commit()

    return success_response(
        {**tokens, "user": user.to_dict()},
        message="Login successful",
    )


@auth_bp.post("/refresh")
@rate_limit(20, 60, scope="auth_refresh")
def refresh_token():
    data = request.get_json(silent=True) or {}
    raw_refresh = (data.get("refresh_token") or "").strip()
    if not raw_refresh:
        return error_response("Refresh token is required", 401)

    try:
        payload = decode_token(raw_refresh)
        user_id = int(payload["sub"])
    except jwt.ExpiredSignatureError:
        return error_response("Refresh token expired. Please sign in again.", 401)
    except (jwt.InvalidTokenError, ValueError, KeyError):
        return error_response("Invalid refresh token", 401)

    # Strictly enforce token type == refresh (never allow access tokens to mint refresh tokens)
    if payload.get("type") != "refresh":
        return error_response("Invalid token type. A refresh token is required.", 401)

    if is_token_revoked(payload.get("jti")):
        return error_response("Refresh token has been revoked. Please sign in again.", 401)

    user = db.session.get(User, user_id)
    if not user or not user.is_active:
        return error_response("User account is inactive or not found", 401)

    if int(payload.get("tv", 1)) != int(getattr(user, "token_version", 1) or 1):
        return error_response("Session invalidated. Please sign in again.", 401)

    revoke_token_payload(payload)
    tokens = create_token_pair(user)
    db.session.commit()
    return success_response({**tokens, "user": user.to_dict()}, message="Token refreshed")


@auth_bp.post("/logout")
@auth_required
def logout():
    user = g.current_user
    if hasattr(g, "token_payload") and g.token_payload:
        revoke_token_payload(g.token_payload)

    data = request.get_json(silent=True) or {}
    raw_refresh = (data.get("refresh_token") or "").strip()
    if raw_refresh:
        try:
            ref_payload = decode_token(raw_refresh)
            if int(ref_payload.get("sub", -1)) == user.id:
                revoke_token_payload(ref_payload)
        except (jwt.InvalidTokenError, ValueError, KeyError):
            pass

    log_audit("LOGOUT", "user", user.id, f"User {user.username} logged out", user_id=user.id, shop_id=user.shop_id)
    db.session.commit()
    return success_response(None, message="Logged out successfully")


@auth_bp.post("/forgot-password")
@rate_limit(5, 60, scope="auth_forgot_password")
def forgot_password():
    """Verify registered username + user's personal phone/email (never receipt-public shop info) and reset password."""
    data = request.get_json(silent=True) or {}
    username = (data.get("username") or "").strip()
    contact = (data.get("contact") or data.get("email") or data.get("phone") or "").strip()
    new_password = data.get("new_password") or ""

    if not username or not contact or len(new_password) < 6:
        return error_response("Username, registered email/phone, and new password (6+ chars) are required", 400)

    user = User.query.filter_by(username=username).first()
    if not user:
        return error_response("Account verification failed", 403)

    matches_email = bool(user.email and user.email.lower() == contact.lower())
    matches_phone = bool(user.phone and user.phone.strip() == contact)
    if not (matches_email or matches_phone):
        log_audit("RESET_PASSWORD_FAILED", "user", user.id, f"Failed recovery verification for {username}", user_id=user.id, shop_id=user.shop_id)
        db.session.commit()
        return error_response("Account verification failed", 403)

    user.password_hash = hash_password(new_password)
    user.token_version = int(getattr(user, "token_version", 1) or 1) + 1
    log_audit("RESET_PASSWORD", "user", user.id, f"Password reset via verification for {username}", user_id=user.id, shop_id=user.shop_id)
    db.session.commit()
    return success_response(None, message="Password has been reset. You can now sign in.")


@auth_bp.post("/register")
@auth_required
def register():
    """Register a new staff or admin user within the current shop."""
    role_name = g.current_user.role.name if g.current_user.role else "staff"
    if role_name != "admin":
        return error_response("Only administrators can register new users", 403)

    data = request.get_json(silent=True) or {}
    username = (data.get("username") or "").strip()
    full_name = (data.get("full_name") or "").strip()
    password = data.get("password") or ""
    email = (data.get("email") or "").strip() or None
    phone = (data.get("phone") or "").strip() or None
    requested_role = (data.get("role") or "staff").strip().lower()
    perms = data.get("permissions")
    if isinstance(perms, list):
        perms_str = ",".join(str(p).strip() for p in perms if str(p).strip())
    elif isinstance(perms, str):
        perms_str = perms.strip()
    else:
        perms_str = None

    if not username or not full_name or len(password) < 6:
        return error_response(
            "Username, full_name, and password (minimum 6 characters) are required", 400
        )

    if User.query.filter_by(username=username).first():
        return error_response("Username is already taken", 409)
    if email and User.query.filter_by(email=email).first():
        return error_response("Email is already registered", 409)

    role = Role.query.filter_by(name=requested_role).first()
    if not role:
        return error_response("Invalid role. Must be 'admin' or 'staff'", 400)

    shop_id = current_shop_id()
    user = User(
        shop_id=shop_id,
        role_id=role.id,
        username=username,
        full_name=full_name,
        email=email,
        phone=phone,
        permissions=perms_str,
        password_hash=hash_password(password),
        is_active=True,
    )
    db.session.add(user)
    db.session.flush()
    db.session.add(UserRole(user_id=user.id, role_id=role.id))
    log_audit("CREATE_USER", "user", user.id, f"Registered user {username} ({requested_role})")
    db.session.commit()

    return success_response(user.to_dict(), message="User registered successfully", status_code=201)


@auth_bp.post("/change-password")
@auth_required
def change_password():
    data = request.get_json(silent=True) or {}
    current_password = data.get("current_password") or ""
    new_password = data.get("new_password") or ""

    if not current_password or len(new_password) < 6:
        return error_response(
            "Current password and a new password (at least 6 characters) are required", 400
        )

    user = g.current_user
    valid_pw, _ = verify_password(user.password_hash, current_password)
    if not valid_pw:
        return error_response("Current password is incorrect", 400)

    user.password_hash = hash_password(new_password)
    user.token_version = int(getattr(user, "token_version", 1) or 1) + 1
    log_audit("CHANGE_PASSWORD", "user", user.id, f"User {user.username} changed password")
    db.session.commit()

    return success_response(None, message="Password updated successfully")


@auth_bp.get("/me")
@auth_required
def get_profile():
    return success_response(g.current_user.to_dict(), message="Profile fetched")


@auth_bp.put("/me")
@auth_required
def update_profile():
    data = request.get_json(silent=True) or {}
    user = g.current_user
    if "full_name" in data and (data["full_name"] or "").strip():
        user.full_name = data["full_name"].strip()
    if "phone" in data:
        user.phone = (data["phone"] or "").strip() or None
    if "email" in data:
        email = (data["email"] or "").strip() or None
        if email and email != user.email and User.query.filter_by(email=email).first():
            return error_response("Email already in use", 409)
        user.email = email
    log_audit("UPDATE_PROFILE", "user", user.id, f"Updated own profile {user.username}")
    db.session.commit()
    return success_response(user.to_dict(), message="Profile updated")


@users_bp.get("")
@role_required("admin")
def list_users():
    page = request.args.get("page", type=int)
    per_page = min(100, max(1, request.args.get("per_page", 50, type=int)))
    query = User.query.filter_by(shop_id=current_shop_id()).order_by(User.id.asc())
    if page is not None:
        pagination = query.paginate(page=max(1, page), per_page=per_page, error_out=False)
        return success_response(
            [u.to_dict() for u in pagination.items],
            meta={"page": max(1, page), "per_page": per_page, "total": pagination.total, "pages": pagination.pages},
        )
    users = query.all()
    return success_response([u.to_dict() for u in users])


@users_bp.put("/<int:user_id>")
@role_required("admin")
def update_user(user_id):
    user = User.query.filter_by(id=user_id, shop_id=current_shop_id()).first()
    if not user:
        return error_response("User not found", 404)

    data = request.get_json(silent=True) or {}
    if "full_name" in data and data["full_name"]:
        user.full_name = data["full_name"].strip()
    if "phone" in data:
        user.phone = (data["phone"] or "").strip() or None
    if "email" in data:
        email = (data["email"] or "").strip() or None
        if email and email != user.email and User.query.filter_by(email=email).first():
            return error_response("Email already in use", 409)
        user.email = email
    if "permissions" in data:
        perms = data["permissions"]
        if isinstance(perms, list):
            user.permissions = ",".join(str(p).strip() for p in perms if str(p).strip())
        elif isinstance(perms, str):
            user.permissions = perms.strip()
    if "password" in data and data["password"] and len(data["password"]) >= 6:
        user.password_hash = hash_password(data["password"])
        user.token_version = int(getattr(user, "token_version", 1) or 1) + 1
    if "is_active" in data:
        if user.id == g.current_user.id and not data["is_active"]:
            return error_response("You cannot deactivate your own active account", 400)
        user.is_active = bool(data["is_active"])
        if not user.is_active:
            user.token_version = int(getattr(user, "token_version", 1) or 1) + 1
    if "role" in data:
        role = Role.query.filter_by(name=str(data["role"]).lower()).first()
        if not role:
            return error_response("Invalid role", 400)
        user.role_id = role.id
        UserRole.query.filter_by(user_id=user.id).delete()
        db.session.add(UserRole(user_id=user.id, role_id=role.id))

    log_audit("UPDATE_USER", "user", user.id, f"Updated user {user.username}")
    db.session.commit()
    return success_response(user.to_dict(), message="User updated")
