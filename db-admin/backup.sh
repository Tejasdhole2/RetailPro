#!/usr/bin/env bash
set -euo pipefail

# Secure Cloud MySQL Backup Script
# Usage:
#   export DB_HOST="..." DB_PORT="3306" DB_NAME="retailpro_db" DB_USER="retailpro_backup" DB_PASS="..."
#   ./backup.sh

: "${DB_HOST:?Set DB_HOST}"
: "${DB_NAME:=retailpro_db}"
: "${DB_PORT:=3306}"
: "${DB_USER:?Set DB_USER}"
: "${DB_PASS:?Set DB_PASS}"

BACKUP_DIR="${BACKUP_DIR:-./backups}"
RETENTION_DAYS="${RETENTION_DAYS:-14}"
mkdir -p "$BACKUP_DIR"

STAMP="$(date -u +%Y%m%d_%H%M%S)"
OUT_FILE="${BACKUP_DIR}/${DB_NAME}_${STAMP}.sql.gz"

MYSQL_PWD="$DB_PASS" mysqldump \
  --host="$DB_HOST" \
  --port="$DB_PORT" \
  --user="$DB_USER" \
  --ssl-mode=REQUIRED \
  --single-transaction \
  --routines \
  --triggers \
  --hex-blob \
  "$DB_NAME" | gzip -9 > "$OUT_FILE"

chmod 600 "$OUT_FILE"
find "$BACKUP_DIR" -type f -name "${DB_NAME}_*.sql.gz" -mtime "+${RETENTION_DAYS}" -delete
echo "Backup created: $OUT_FILE"
