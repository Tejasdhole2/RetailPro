from argon2 import PasswordHasher, Type
from argon2.exceptions import InvalidHashError, VerificationError, VerifyMismatchError
from werkzeug.security import check_password_hash as _werkzeug_check

_HASHER = PasswordHasher(
    time_cost=2,
    memory_cost=19456,  # ~19 MiB OWASP baseline for Argon2id
    parallelism=1,
    hash_len=32,
    salt_len=16,
    type=Type.ID,
)


def hash_password(raw_password: str) -> str:
    return _HASHER.hash(raw_password)


def verify_password(stored_hash: str, raw_password: str) -> tuple[bool, bool]:
    """
    Verify password against Argon2id or legacy Werkzeug hash.
    Returns (is_valid, needs_rehash).
    """
    if not stored_hash or raw_password is None:
        return False, False

    if stored_hash.startswith("$argon2"):
        try:
            _HASHER.verify(stored_hash, raw_password)
            return True, _HASHER.check_needs_rehash(stored_hash)
        except (VerifyMismatchError, VerificationError, InvalidHashError):
            return False, False

    # Legacy Werkzeug fallback (scrypt / pbkdf2); upgrade transparently to Argon2id on login
    try:
        valid = _werkzeug_check(stored_hash, raw_password)
        return valid, valid
    except Exception:
        return False, False
