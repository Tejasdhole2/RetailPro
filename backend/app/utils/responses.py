from datetime import datetime
from decimal import Decimal, InvalidOperation, ROUND_HALF_UP
from flask import jsonify


def success_response(data=None, message="Success", status_code=200, meta=None):
    payload = {
        "success": True,
        "message": message,
        "data": data,
    }
    if meta is not None:
        payload["meta"] = meta
    return jsonify(payload), status_code


def error_response(message="An error occurred", status_code=400, errors=None):
    payload = {
        "success": False,
        "message": message,
    }
    if errors is not None:
        payload["errors"] = errors
    return jsonify(payload), status_code


def to_decimal(value, default="0.00"):
    if value is None or value == "":
        return Decimal(default)
    try:
        d = Decimal(str(value))
        return d.quantize(Decimal("0.01"), rounding=ROUND_HALF_UP)
    except (InvalidOperation, ValueError, TypeError):
        raise ValueError(f"Invalid numeric value: {value}")


def parse_int_field(value, field_name: str, default=None):
    if value is None or (isinstance(value, str) and value.strip() == ""):
        if default is not None:
            return default
        raise ValueError(f"{field_name} is required")
    try:
        return int(value)
    except (TypeError, ValueError):
        raise ValueError(f"{field_name} must be a whole number")


def parse_date_str(raw: str, field_name: str = "date") -> str | None:
    if not raw:
        return None
    cleaned = raw.strip()
    try:
        datetime.strptime(cleaned, "%Y-%m-%d")
        return cleaned
    except ValueError:
        raise ValueError(f"Invalid {field_name} format. Expected YYYY-MM-DD")
