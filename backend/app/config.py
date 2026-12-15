import os
import ssl
from urllib.parse import parse_qsl, urlencode, urlsplit, urlunsplit
from dotenv import load_dotenv

basedir = os.path.abspath(os.path.dirname(os.path.dirname(__file__)))
load_dotenv(os.path.join(basedir, ".env"))

_SSL_MODES_REQUIRING_TLS = {"REQUIRED", "VERIFY_CA", "VERIFY_IDENTITY"}


def _extract_ssl_mode_and_strip(url: str) -> tuple[str, bool]:
    """Strip any ssl-mode query parameter before PyMySQL sees it and report whether TLS is required."""
    parts = urlsplit(url)
    if not parts.query:
        return url, False

    raw_params = parse_qsl(parts.query, keep_blank_values=True)
    kept_params = []
    ssl_required = False
    for k, v in raw_params:
        if k.strip().lower() == "ssl-mode":
            if (v or "").strip().upper() in _SSL_MODES_REQUIRING_TLS:
                ssl_required = True
            continue
        kept_params.append((k, v))

    clean_query = urlencode(kept_params)
    clean_url = urlunsplit((parts.scheme, parts.netloc, parts.path, clean_query, parts.fragment))
    return clean_url, ssl_required


def _parse_db_url(raw_url: str | None, *, require_in_prod: bool = False) -> tuple[str, bool]:
    cleaned_raw = (raw_url or "").strip()
    if not cleaned_raw:
        is_prod = os.environ.get("FLASK_ENV", "").strip().lower() == "production"
        if require_in_prod and is_prod:
            raise RuntimeError(
                "DATABASE_URL environment variable must be set when FLASK_ENV=production."
            )
        return "mysql+pymysql://root:@127.0.0.1:3306/retailpro_db?charset=utf8mb4", False

    url = cleaned_raw
    if url.startswith("mysql://"):
        url = "mysql+pymysql://" + url[len("mysql://"):]
    elif url.startswith("postgres://"):
        url = "postgresql+psycopg2://" + url[len("postgres://"):]

    url, ssl_from_url = _extract_ssl_mode_and_strip(url)

    if url.startswith("mysql+pymysql://") and "charset=" not in url.lower():
        sep = "&" if "?" in url else "?"
        url = f"{url}{sep}charset=utf8mb4"
    return url, ssl_from_url


def normalize_db_url(raw_url: str | None) -> str:
    clean_url, _ = _parse_db_url(raw_url, require_in_prod=False)
    return clean_url


def _build_ssl_context():
    ssl_ca = (os.environ.get("DB_SSL_CA") or "").strip() or None
    ctx = ssl.create_default_context(cafile=ssl_ca)
    ctx.check_hostname = True
    ctx.verify_mode = ssl.CERT_REQUIRED
    return ctx


def build_engine_options(raw_db_url: str | None = None):
    opts = {
        "pool_pre_ping": True,
        "pool_recycle": int(os.environ.get("DB_POOL_RECYCLE", "280")),
        "pool_size": int(os.environ.get("DB_POOL_SIZE", "4")),
        "max_overflow": int(os.environ.get("DB_MAX_OVERFLOW", "2")),
        "pool_timeout": int(os.environ.get("DB_POOL_TIMEOUT", "30")),
        "isolation_level": "READ COMMITTED",
    }
    url_to_check = raw_db_url if raw_db_url is not None else os.environ.get("DATABASE_URL")
    _, ssl_from_url = _parse_db_url(url_to_check, require_in_prod=False)
    ssl_from_env = os.environ.get("DB_SSL_REQUIRED", "").lower() in ("1", "true", "yes")
    if ssl_from_env or ssl_from_url:
        opts["connect_args"] = {"ssl": _build_ssl_context()}
    return opts


def _resolve_jwt_secret() -> str:
    env_secret = (os.environ.get("JWT_SECRET_KEY") or os.environ.get("SECRET_KEY") or "").strip()
    if env_secret:
        return env_secret
    is_prod = os.environ.get("FLASK_ENV", "").strip().lower() == "production"
    if is_prod and os.environ.get("ALLOW_EPHEMERAL_SECRET", "").lower() not in ("1", "true", "yes"):
        raise RuntimeError(
            "JWT_SECRET_KEY environment variable must be set when FLASK_ENV=production."
        )
    return os.urandom(32).hex()


def _resolve_config_db() -> tuple[str, dict]:
    raw_url = os.environ.get("DATABASE_URL")
    uri, ssl_from_url = _parse_db_url(raw_url, require_in_prod=True)
    opts = build_engine_options(raw_url)
    if ssl_from_url and "connect_args" not in opts:
        opts["connect_args"] = {"ssl": _build_ssl_context()}
    return uri, opts


class Config:
    SECRET_KEY = _resolve_jwt_secret()
    JWT_SECRET_KEY = SECRET_KEY
    JWT_ACCESS_EXPIRY_MINUTES = int(os.environ.get("JWT_ACCESS_EXPIRY_MINUTES", "60"))
    JWT_REFRESH_EXPIRY_DAYS = int(os.environ.get("JWT_REFRESH_EXPIRY_DAYS", "30"))
    CORS_ORIGINS = os.environ.get("CORS_ORIGINS", "*")
    MAX_CONTENT_LENGTH = int(os.environ.get("MAX_CONTENT_LENGTH_BYTES", str(10 * 1024 * 1024)))
    RATE_LIMIT_ENABLED = os.environ.get("RATE_LIMIT_ENABLED", "true").lower() in ("1", "true", "yes")
    TRUST_PROXY_HEADERS = os.environ.get("TRUST_PROXY_HEADERS", "true").lower() in ("1", "true", "yes")
    OBJECT_STORAGE_BACKEND = (os.environ.get("OBJECT_STORAGE_BACKEND") or "").strip().lower() or (
        "s3" if os.environ.get("S3_BUCKET") else "filesystem"
    )
    OBJECT_STORAGE_DIR = (os.environ.get("OBJECT_STORAGE_DIR") or "").strip() or None
    SQLALCHEMY_DATABASE_URI, SQLALCHEMY_ENGINE_OPTIONS = _resolve_config_db()
    SQLALCHEMY_TRACK_MODIFICATIONS = False
    AUTO_INIT_DB = os.environ.get("AUTO_INIT_DB", "true").lower() in ("1", "true", "yes")
    JSON_SORT_KEYS = False


class TestConfig(Config):
    TESTING = True
    AUTO_INIT_DB = False
    RATE_LIMIT_ENABLED = True
    TRUST_PROXY_HEADERS = False
    OBJECT_STORAGE_BACKEND = "filesystem"
    SECRET_KEY = "test-jwt-secret-key-for-unit-tests-min-32-chars"
    JWT_SECRET_KEY = SECRET_KEY
    JWT_ACCESS_EXPIRY_MINUTES = 60
    JWT_REFRESH_EXPIRY_DAYS = 30
    SQLALCHEMY_DATABASE_URI = normalize_db_url(
        os.environ.get(
            "TEST_DATABASE_URL",
            "mysql+pymysql://root:@127.0.0.1:3306/retailpro_test_db?charset=utf8mb4",
        )
    )
    SQLALCHEMY_ENGINE_OPTIONS = {
        "pool_pre_ping": True,
        "isolation_level": "READ COMMITTED",
    }
