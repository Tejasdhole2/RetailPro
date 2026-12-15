-- RetailPro Electricals Initial Reference Data
-- Clean Electrical Shop configuration & categories

USE retailpro_db;

INSERT IGNORE INTO roles (id, name, description) VALUES
(1, 'admin', 'Store Owner / Administrator with full access'),
(2, 'staff', 'Cashier / Billing Staff with POS and inventory viewing access');

INSERT INTO shop_settings (
    id, shop_name, tagline, address, phone, email, gstin,
    default_gst_percent, invoice_prefix, currency_symbol, currency_code,
    receipt_footer, low_stock_alerts_enabled
) VALUES (
    1,
    'RetailPro Electricals',
    'Switches, Wiring, Lighting & Electrical Supplies',
    '42 MG Road, Indiranagar, Bengaluru, Karnataka 560038',
    '+91 98765 43210',
    'billing@retailpro.example.com',
    '29ABCDE1234F1Z5',
    18.00,
    'ELE',
    UNHEX('E282B9'),
    'INR',
    'Thank you for shopping at RetailPro Electricals!',
    1
)
ON DUPLICATE KEY UPDATE
    shop_name = VALUES(shop_name),
    tagline = VALUES(tagline),
    default_gst_percent = VALUES(default_gst_percent),
    invoice_prefix = VALUES(invoice_prefix),
    currency_symbol = VALUES(currency_symbol),
    receipt_footer = VALUES(receipt_footer);

INSERT IGNORE INTO categories (id, name, description) VALUES
(1, 'Wires & Cables', 'FR/FRLS copper wires, armored & flexible cables'),
(2, 'Switches & Sockets', 'Modular switches, 6A/16A sockets, regulator plates'),
(3, 'LED Lights & Fans', 'LED bulbs, tube lights, panels, ceiling & exhaust fans'),
(4, 'MCB & Switchgear', 'MCBs, RCCBs, isolators, distribution boards'),
(5, 'Conduits & Fittings', 'PVC pipes, junction boxes, bends, saddles, tapes'),
(6, 'Tools & Inverters', 'Testers, multimeters, stabilizers, batteries');
