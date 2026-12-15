import random
from ..models import Product


def compute_ean13_check_digit(twelve_digits: str) -> str:
    total = 0
    for idx, ch in enumerate(twelve_digits):
        digit = int(ch)
        total += digit if idx % 2 == 0 else digit * 3
    check = (10 - (total % 10)) % 10
    return str(check)


def generate_unique_ean13(shop_id: int = 1) -> str:
    """Generate a valid unique 13-digit EAN-13 barcode per shop with Indian prefix 890."""
    for _ in range(50):
        body = "890" + "".join(str(random.randint(0, 9)) for _ in range(9))
        candidate = body + compute_ean13_check_digit(body)
        if not Product.query.filter_by(shop_id=shop_id, barcode=candidate).first():
            return candidate
    raise RuntimeError("Failed to generate a unique EAN-13 barcode")


def generate_unique_sku(prefix: str = "RP", shop_id: int = 1) -> str:
    for _ in range(50):
        candidate = f"{prefix}-{random.randint(10000, 99999)}"
        if not Product.query.filter_by(shop_id=shop_id, sku=candidate).first():
            return candidate
    raise RuntimeError("Failed to generate a unique SKU")
