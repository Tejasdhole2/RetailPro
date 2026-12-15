# RetailPro Cloud Database Administration Portal

This directory provides a **standalone, hardened phpMyAdmin web portal** completely separate from the RetailPro Android application and public Flask API.

## Capabilities for Authorized Administrators
- **View Tables & Records**: Browse all 22 `retailpro_db` tables (`shops`, `users`, `products`, `bills`, `bill_items`, `customers`, `suppliers`, `warranties`, `expenses`, `sales_returns`, `audit_logs`, `revoked_tokens`, etc.).
- **Search Records**: Use phpMyAdmin's built-in table search and parameterized filtering.
- **Inspect Database Relationships**: Open **Database -> Designer** or **Structure -> Relation view** to inspect all foreign keys (`shop_id`, `category_id`, `supplier_id`, `bill_id`, `customer_id`, etc.).
- **Manage Permitted Records**: Perform controlled administrative edits using least-privilege MySQL accounts.
- **Monitor Database Activity**: Review the `audit_logs` table and phpMyAdmin **Status -> Monitor / Processes**.
- **Perform Backups**: Use **Export** in phpMyAdmin or run `./backup.sh` (`mysqldump --single-transaction --ssl-mode=REQUIRED`).

## Security Controls Applied
1. **Isolated from Android App**: The Android APK contains zero admin portal URLs, MySQL hosts, or DB credentials.
2. **HTTPS Only (`TLSv1.2` / `TLSv1.3`)**: Enforced at both Nginx (`ForceSSL=true`) and MySQL (`ssl=true`, `ssl_verify=true`).
3. **Dual Authentication**: Nginx HTTP Basic Auth (`nginx/.htpasswd`) + MySQL cookie authentication (`AllowRoot=false`, `AllowNoPassword=false`).
4. **No Arbitrary Server Connections**: `PMA_ARBITRARY=0` and `AllowArbitraryServer=false`.
5. **IP Allowlist & Rate Limiting**: Configure `allow` / `deny` rules in `db-admin/nginx/default.conf` to permit only trusted office or VPN IP addresses.

## Setup Instructions
1. Copy `.env.example` to `.env` and fill in your cloud MySQL host, `PMA_ABSOLUTE_URI`, and a 32+ character `PMA_BLOWFISH_SECRET`.
2. Place your TLS certificate/key at `db-admin/certs/admin.crt` and `db-admin/certs/admin.key`, and your cloud MySQL CA bundle at `db-admin/certs/db-ca.pem`.
3. Create HTTP Basic Auth credentials:
   ```bash
   htpasswd -c db-admin/nginx/.htpasswd dbadmin
   ```
4. Create a dedicated MySQL admin account (avoid using `root`) with TLS required:
   ```sql
   CREATE USER 'retailpro_dba'@'%' IDENTIFIED BY 'STRONG_PASSWORD' REQUIRE SSL;
   GRANT SELECT, INSERT, UPDATE, DELETE, SHOW VIEW, LOCK TABLES, TRIGGER ON retailpro_db.* TO 'retailpro_dba'@'%';
   FLUSH PRIVILEGES;
   ```
5. Restrict IP access in `db-admin/nginx/default.conf`, then start the portal:
   ```bash
   cd db-admin
   docker compose up -d
   ```
6. Access securely at `https://db-admin.your-domain.com:8443/`.
