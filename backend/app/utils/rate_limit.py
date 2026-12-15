from collections import defaultdict, deque
from functools import wraps
import threading
import time
from flask import current_app, request
from .responses import error_response

_LOCK = threading.Lock()
_BUCKETS = defaultdict(deque)


def _client_key(scope: str) -> str:
    ip = (request.remote_addr or "unknown").strip()
    return f"{scope}:{ip}"


def reset_rate_limits():
    with _LOCK:
        _BUCKETS.clear()


def rate_limit(limit: int, window_seconds: int = 60, scope: str = "global"):
    """Thread-safe sliding window rate limiter decorator for sensitive auth/public routes."""

    def decorator(fn):
        @wraps(fn)
        def wrapper(*args, **kwargs):
            if not current_app.config.get("RATE_LIMIT_ENABLED", True):
                return fn(*args, **kwargs)
            key = _client_key(scope)
            now = time.monotonic()
            cutoff = now - window_seconds
            with _LOCK:
                q = _BUCKETS[key]
                while q and q[0] < cutoff:
                    q.popleft()
                if len(q) >= limit:
                    return error_response(
                        "Too many requests. Please wait a moment and try again.",
                        429,
                    )
                q.append(now)
            return fn(*args, **kwargs)

        return wrapper

    return decorator
