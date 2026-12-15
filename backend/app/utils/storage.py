import hashlib
import os
import uuid
from typing import Optional, Tuple

from flask import current_app
from werkzeug.utils import secure_filename

from ..extensions import db
from ..models import MediaAsset, StoredImage


def _detect_image_format(raw: bytes) -> Optional[Tuple[str, str]]:
    """Verify binary magic header so non-image payloads cannot spoof extensions."""
    if not raw:
        return None
    if raw.startswith(b"\x89PNG\r\n\x1a\n"):
        return ("png", "image/png")
    if raw.startswith(b"\xff\xd8\xff"):
        return ("jpg", "image/jpeg")
    if len(raw) >= 12 and raw[:4] == b"RIFF" and raw[8:12] == b"WEBP":
        return ("webp", "image/webp")
    return None


def validate_image_bytes(raw: bytes, max_bytes: int = 5 * 1024 * 1024) -> Tuple[bytes, str, str]:
    if not raw:
        raise ValueError("Empty image payload")
    if len(raw) > max_bytes:
        raise ValueError(f"Image exceeds {max_bytes // (1024 * 1024)} MB limit")
    detected = _detect_image_format(raw)
    if not detected:
        raise ValueError("Unsupported or invalid image format. Use JPG, PNG, or WEBP.")
    ext, mime = detected
    return raw, ext, mime


class ObjectStorageService:
    """Stores images, logos, and invoice attachments in S3/R2 object storage or local disk object store (never SQL BLOBs)."""

    def __init__(self):
        self.backend = (os.environ.get("OBJECT_STORAGE_BACKEND") or "").strip().lower()
        if not self.backend:
            self.backend = "s3" if os.environ.get("S3_BUCKET") else "filesystem"

    def _local_root(self) -> str:
        configured = current_app.config.get("OBJECT_STORAGE_DIR")
        root = configured or os.path.abspath(os.path.join(current_app.root_path, "..", "object_storage"))
        os.makedirs(root, exist_ok=True)
        return root

    def _s3_client(self):
        import boto3  # optional dependency loaded when OBJECT_STORAGE_BACKEND=s3

        kwargs = {}
        if os.environ.get("S3_REGION"):
            kwargs["region_name"] = os.environ["S3_REGION"]
        if os.environ.get("S3_ENDPOINT_URL"):
            kwargs["endpoint_url"] = os.environ["S3_ENDPOINT_URL"]
        if os.environ.get("AWS_ACCESS_KEY_ID") and os.environ.get("AWS_SECRET_ACCESS_KEY"):
            kwargs["aws_access_key_id"] = os.environ["AWS_ACCESS_KEY_ID"]
            kwargs["aws_secret_access_key"] = os.environ["AWS_SECRET_ACCESS_KEY"]
        return boto3.client("s3", **kwargs)

    def save_asset(
        self,
        *,
        shop_id: int,
        asset_type: str,
        raw_bytes: bytes,
        ext: str,
        mime_type: str,
        prefix: str,
    ) -> Tuple[str, MediaAsset]:
        file_key = secure_filename(f"{prefix}_{uuid.uuid4().hex}.{ext}")
        object_key = f"shop_{shop_id}/{asset_type}/{file_key}"
        sha256 = hashlib.sha256(raw_bytes).hexdigest()

        backend_used = self.backend
        if backend_used == "s3":
            bucket = os.environ.get("S3_BUCKET")
            if not bucket:
                raise RuntimeError("S3_BUCKET is required when OBJECT_STORAGE_BACKEND=s3")
            client = self._s3_client()
            client.put_object(
                Bucket=bucket,
                Key=object_key,
                Body=raw_bytes,
                ContentType=mime_type,
                Metadata={"shop_id": str(shop_id), "asset_type": asset_type},
            )
            public_base = (os.environ.get("S3_PUBLIC_BASE_URL") or "").strip().rstrip("/")
            public_url = f"{public_base}/{object_key}" if public_base else None
        else:
            backend_used = "filesystem"
            full_path = os.path.abspath(os.path.join(self._local_root(), object_key))
            root_real = os.path.abspath(self._local_root())
            if not full_path.startswith(root_real + os.sep):
                raise ValueError("Invalid object storage path")
            os.makedirs(os.path.dirname(full_path), exist_ok=True)
            with open(full_path, "wb") as fh:
                fh.write(raw_bytes)
            public_url = None

        asset = MediaAsset(
            shop_id=shop_id,
            asset_type=asset_type,
            file_key=file_key,
            object_key=object_key,
            mime_type=mime_type,
            size_bytes=len(raw_bytes),
            storage_provider=backend_used,
            checksum_sha256=sha256,
            public_url=public_url,
        )
        db.session.add(asset)
        return file_key, asset

    def load_asset_bytes(
        self,
        *,
        shop_id: int,
        file_key: str,
        legacy_disk_folder: Optional[str] = None,
    ) -> Optional[Tuple[bytes, str]]:
        safe_key = secure_filename(os.path.basename(file_key))
        if not safe_key or safe_key != file_key:
            return None

        asset = MediaAsset.query.filter_by(shop_id=shop_id, file_key=safe_key).first()
        if asset:
            if asset.storage_provider == "s3":
                bucket = os.environ.get("S3_BUCKET")
                if bucket:
                    obj = self._s3_client().get_object(Bucket=bucket, Key=asset.object_key)
                    return obj["Body"].read(), asset.mime_type
            else:
                full_path = os.path.abspath(os.path.join(self._local_root(), asset.object_key))
                if os.path.isfile(full_path):
                    with open(full_path, "rb") as fh:
                        return fh.read(), asset.mime_type

        # Read-only fallback for pre-migration DB StoredImage rows scoped to this shop
        legacy_db = StoredImage.query.filter_by(shop_id=shop_id, image_key=safe_key).first()
        if legacy_db:
            return legacy_db.data, legacy_db.mime_type

        # Optional legacy local disk fallback for pre-migration shops
        if legacy_disk_folder and os.path.isdir(legacy_disk_folder):
            candidate = os.path.abspath(os.path.join(legacy_disk_folder, safe_key))
            if candidate.startswith(os.path.abspath(legacy_disk_folder) + os.sep) and os.path.isfile(candidate):
                ext = safe_key.rsplit(".", 1)[-1].lower() if "." in safe_key else "jpg"
                mime = "image/png" if ext == "png" else ("image/webp" if ext == "webp" else "image/jpeg")
                with open(candidate, "rb") as fh:
                    return fh.read(), mime

        return None


storage_service = ObjectStorageService()
