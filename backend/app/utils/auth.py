from datetime import datetime, timedelta, timezone
from functools import wraps
import uuid
import jwt
from flask import current_app, g, request
from ..extensions import db
from ..models import AuditLog, RevokedToken, User
from .responses import error_response


def current_shop_id() -> int:
    return getattr(g, "shop_id", 1) or 1


def create_access_token(user: User) -> str:
    now = datetime.now(timezone.utc)
    minutes = current_app.config.get("JWT_ACCESS_EXPIRY_MINUTES", 60)
    payload = {
        "sub": str(user.id),
        "shop_id": int(user.shop_id or 1),
        "username": user.username,
        "role": user.role.name if user.role else "staff",
        "type": "access",
        "tv": int(getattr(user, "token_version", 1) or 1),
        "jti": uuid.uuid4().hex,
        "iat": now,
        "exp": now + timedelta(minutes=minutes),
    }
    return jwt.encode(payload, current_app.config["JWT_SECRET_KEY"], algorithm="HS256")


def create_refresh_token(user: User) -> str:
    now = datetime.now(timezone.utc)
    days = current_app.config.get("JWT_REFRESH_EXPIRY_DAYS", 30)
    payload = {
        "sub": str(user.id),
        "shop_id": int(user.shop_id or 1),
        "type": "refresh",
        "tv": int(getattr(user, "token_version", 1) or 1),
        "jti": uuid.uuid4().hex,
        "iat": now,
        "exp": now + timedelta(days=days),
    }
    return jwt.encode(payload, current_app.config["JWT_SECRET_KEY"], algorithm="HS256")


def create_token_pair(user: User) -> dict:
    access_token = create_access_token(user)
    refresh_token = create_refresh_token(user)
    expires_in = int(current_app.config.get("JWT_ACCESS_EXPIRY_MINUTES", 60)) * 60
    return {
        "token": access_token,
        "access_token": access_token,
        "refresh_token": refresh_token,
        "expires_in": expires_in,
    }


def decode_token(token: str):
    return jwt.decode(
        token,
        current_app.config["JWT_SECRET_KEY"],
        algorithms=["HS256"],
    )


def is_token_revoked(jti: str) -> bool:
    if not jti:
        return False
    return RevokedToken.query.filter_by(jti=jti).first() is not None


def revoke_token_payload(payload: dict):
    jti = payload.get("jti")
    if not jti or is_token_revoked(jti):
        return
    exp_ts = payload.get("exp")
    if isinstance(exp_ts, (int, float)):
        expires_at = datetime.fromtimestamp(exp_ts, tz=timezone.utc).replace(tzinfo=None)
    else:
        expires_at = datetime.now(timezone.utc).replace(tzinfo=None) + timedelta(days=30)
    db.session.add(
        RevokedToken(
            jti=jti,
            token_type=payload.get("type", "access"),
            user_id=int(payload["sub"]) if payload.get("sub") else None,
            expires_at=expires_at,
        )
    )


def auth_required(fn):
    @wraps(fn)
    def wrapper(*args, **kwargs):
        auth_header = request.headers.get("Authorization", "")
        if not auth_header.startswith("Bearer "):
            return error_response("Authentication token is missing", 401)
        token = auth_header.split(" ", 1)[1].strip()
        if not token:
            return error_response("Authentication token is empty", 401)
        try:
            payload = decode_token(token)
            user_id = int(payload["sub"])
        except jwt.ExpiredSignatureError:
            return error_response("Session expired. Please log in again.", 401)
        except (jwt.InvalidTokenError, ValueError, KeyError):
            return error_response("Invalid authentication token", 401)

        token_type = payload.get("type")
        if token_type is not None and token_type != "access":
            return error_response("Invalid token type for API access", 401)

        if is_token_revoked(payload.get("jti")):
            return error_response("Session has been logged out. Please sign in again.", 401)

        user = db.session.get(User, user_id)
        if not user or not user.is_active:
            return error_response("User account is inactive or not found", 401)

        if int(payload.get("tv", 1)) != int(getattr(user, "token_version", 1) or 1):
            return error_response("Session invalidated. Please sign in again.", 401)

        g.current_user = user
        g.token_payload = payload
        g.shop_id = int(user.shop_id or 1)
        return fn(*args, **kwargs)

    return wrapper


def role_required(*allowed_roles):
    def decorator(fn):
        @wraps(fn)
        @auth_required
        def wrapper(*args, **kwargs):
            role_name = g.current_user.role.name if g.current_user.role else None
            if role_name not in allowed_roles:
                return error_response("You do not have permission for this action", 403)
            return fn(*args, **kwargs)

        return wrapper

    return decorator


def log_audit(action: str, entity_type: str, entity_id=None, details=None, user_id=None, shop_id=None):
    uid = user_id
    if uid is None and hasattr(g, "current_user") and g.current_user is not None:
        uid = g.current_user.id
    sid = shop_id if shop_id is not None else current_shop_id()
    entry = AuditLog(
        shop_id=sid,
        user_id=uid,
        action=action,
        entity_type=entity_type,
        entity_id=entity_id,
        details=details,
        ip_address=request.remote_addr if request else None,
    )
    db.session.add(entry)
