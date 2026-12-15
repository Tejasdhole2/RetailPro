-- Reset all transactional & catalog data for a fresh Electrical Shop start (Shop 1)
-- Preserves shops, user accounts, and roles so existing logins keep working

USE retailpro_db;

SET FOREIGN_KEY_CHECKS = 0;
TRUNCATE TABLE audit_logs;
TRUNCATE TABLE sale_return_items;
TRUNCATE TABLE sales_returns;
TRUNCATE TABLE warranties;
TRUNCATE TABLE expenses;
TRUNCATE TABLE media_assets;
TRUNCATE TABLE stored_images;
TRUNCATE TABLE inventory_transactions;
TRUNCATE TABLE payments;
TRUNCATE TABLE bill_items;
TRUNCATE TABLE bills;
TRUNCATE TABLE purchase_items;
TRUNCATE TABLE purchases;
TRUNCATE TABLE products;
TRUNCATE TABLE customers;
TRUNCATE TABLE suppliers;
TRUNCATE TABLE categories;
SET FOREIGN_KEY_CHECKS = 1;

INSERT INTO categories (id, shop_id, name, description) VALUES
(1, 1, 'Wires & Cables', 'FR/FRLS copper wires, armored & flexible cables'),
(2, 1, 'Switches & Sockets', 'Modular switches, 6A/16A sockets, regulator plates'),
(3, 1, 'LED Lights & Fans', 'LED bulbs, tube lights, panels, ceiling & exhaust fans'),
(4, 1, 'MCB & Switchgear', 'MCBs, RCCBs, isolators, distribution boards'),
(5, 1, 'Conduits & Fittings', 'PVC pipes, junction boxes, bends, saddles, tapes'),
(6, 1, 'Tools & Inverters', 'Testers, multimeters, stabilizers, batteries');

UPDATE shop_settings
SET shop_name = 'RetailPro Electricals',
    tagline = 'Switches, Wiring, Lighting & Electrical Supplies',
    default_gst_percent = 18.00,
    invoice_prefix = 'ELE',
    currency_symbol = UNHEX('E282B9'),
    receipt_footer = 'Thank you for shopping at RetailPro Electricals!'
WHERE shop_id = 1;
