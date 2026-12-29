-- ============================================================================
-- Loopy Shoe Store POS - Seed Demo Data (Migrated & Enriched from Legacy Excel)
-- Demo accounts:
--   admin     / admin123     (ADMIN)
--   sales     / sales123     (SALES_STAFF)
--   warehouse / warehouse123 (WAREHOUSE_STAFF)
-- ============================================================================

-- 1. Brands
INSERT INTO brands (id, name) VALUES
    (1, 'Nike'),
    (2, 'Adidas'),
    (3, 'Biti''s'),
    (4, 'Gucci'),
    (5, 'Dr. Martens'),
    (6, 'Charles & Keith'),
    (7, 'Bata');

-- 2. Categories
INSERT INTO categories (id, name) VALUES
    (1, 'Thể thao'),
    (2, 'Sneaker'),
    (3, 'Giày Tây'),
    (4, 'Boot'),
    (5, 'Giày cao gót');

-- 3. Products (Shoe models)
INSERT INTO products (id, code, name, brand_id, category_id, material, style, description) VALUES
    (1, 'SP001', 'Nike Air Max 90',       1, 1, 'Vải tổng hợp + Đế Air', 'Thể thao',   'Giày chạy bộ và đi chơi năng động, đệm khí Air êm ái'),
    (2, 'SP002', 'Adidas Ultraboost 23',  2, 2, 'Vải lưới Primeknit',    'Sneaker',    'Sneaker đế Boost đàn hồi cao, thoáng khí'),
    (3, 'SP003', 'Biti''s Hunter X',      3, 1, 'Vải + Cao su tổng hợp', 'Thể thao',   'Giày thể thao quốc dân nhẹ, bền bỉ'),
    (4, 'SP004', 'Gucci Horsebit Loafer', 4, 3, 'Da bò thật nguyên tấm', 'Giày Tây',   'Giày lười cao cấp phong cách Ý sang trọng'),
    (5, 'SP005', 'Dr. Martens 1460',      5, 4, 'Da tổng hợp cao cấp',   'Boot',       'Boot cổ cao 8 lỗ huyền thoại, đế chống trượt'),
    (6, 'SP006', 'Charles & Keith Pump',  6, 5, 'Da mịn cao cấp',        'Sang trọng', 'Giày cao gót mũi nhọn thanh lịch công sở'),
    (7, 'SP007', 'Bata Classic Loafer',   7, 3, 'Da thật',               'Lịch lãm',   'Giày tây công sở bền đẹp, giá hợp lý');

-- 4. Product Variants (SKUs by Color x Size, including low-stock items for dashboard alerts)
INSERT INTO product_variants (id, product_id, sku, barcode, color, size, cost_price, selling_price, stock_quantity, min_stock_threshold) VALUES
    -- Nike Air Max 90
    (1,  1, 'NIKE-AM90-BLK-41', '8930001000011', 'Đen',   41, 1650000.00, 2500000.00, 12, 5),
    (2,  1, 'NIKE-AM90-BLK-42', '8930001000028', 'Đen',   42, 1650000.00, 2500000.00, 14, 5),
    (3,  1, 'NIKE-AM90-WHT-42', '8930001000035', 'Trắng', 42, 1650000.00, 2500000.00,  3, 5), -- Low stock alert!
    -- Adidas Ultraboost 23
    (4,  2, 'ADID-UB23-WHT-40', '8930002000010', 'Trắng', 40, 1800000.00, 2700000.00, 10, 5),
    (5,  2, 'ADID-UB23-WHT-41', '8930002000027', 'Trắng', 41, 1800000.00, 2700000.00,  8, 5),
    (6,  2, 'ADID-UB23-BLK-42', '8930002000034', 'Đen',   42, 1800000.00, 2700000.00,  2, 5), -- Low stock alert!
    -- Biti's Hunter X
    (7,  3, 'BITI-HNTX-GRY-42', '8930003000019', 'Xám',   42,  580000.00,  900000.00, 18, 5),
    (8,  3, 'BITI-HNTX-GRY-43', '8930003000026', 'Xám',   43,  580000.00,  900000.00, 25, 5),
    (9,  3, 'BITI-HNTX-BLK-41', '8930003000033', 'Đen',   41,  580000.00,  900000.00, 15, 5),
    -- Gucci Horsebit Loafer
    (10, 4, 'GUCC-LOAF-BRN-40', '8930004000018', 'Nâu',   40, 3500000.00, 5200000.00,  6, 3),
    (11, 4, 'GUCC-LOAF-BLK-41', '8930004000025', 'Đen',   41, 3500000.00, 5200000.00,  5, 3),
    -- Dr. Martens 1460
    (12, 5, 'DRMT-1460-BLK-43', '8930005000017', 'Đen',   43, 2100000.00, 3200000.00,  9, 4),
    (13, 5, 'DRMT-1460-BLK-44', '8930005000024', 'Đen',   44, 2100000.00, 3200000.00,  4, 4), -- At threshold!
    -- Charles & Keith Pump
    (14, 6, 'CKTH-PUMP-BLK-37', '8930006000016', 'Đen',   37, 1550000.00, 2500000.00, 11, 4),
    (15, 6, 'CKTH-PUMP-BEG-38', '8930006000023', 'Kem',   38, 1550000.00, 2500000.00,  7, 4),
    -- Bata Classic Loafer
    (16, 7, 'BATA-LOAF-GRY-41', '8930007000015', 'Xám',   41, 1050000.00, 1700000.00, 14, 5),
    (17, 7, 'BATA-LOAF-BLK-42', '8930007000022', 'Đen',   42, 1050000.00, 1700000.00, 12, 5);

-- 5. Employees (Migrated from DanhSachNhanVien.xlsx)
INSERT INTO employees (id, code, full_name, phone, email, base_salary) VALUES
    (1, 'NV001', 'Nguyễn An',   '0901111222', 'an.nguyen@loopyshoes.vn',   12000000.00),
    (2, 'NV002', 'Trần Bình',   '0903333444', 'binh.tran@loopyshoes.vn',   13000000.00),
    (3, 'NV003', 'Lê Cường',    '0905555666', 'cuong.le@loopyshoes.vn',    12500000.00),
    (4, 'NV004', 'Phạm Dung',   '0907777888', 'dung.pham@loopyshoes.vn',   11000000.00),
    (5, 'NV005', 'Hoàng Em',    '0909999000', 'em.hoang@loopyshoes.vn',    14000000.00);

-- 6. Accounts (BCrypt cost 10 hashes verified with jBCrypt)
INSERT INTO accounts (id, employee_id, username, password_hash, role) VALUES
    (1, 1, 'admin',     '$2a$10$AiHpD1MtG06nK0UyBMV8B.i3EZLNb6jozp9L0CQfU4WgmwyUsgS3m', 'ADMIN'),
    (2, 2, 'sales',     '$2a$10$YGXGHAu8/SBlv.NI/OpwIeGgZ92uiw0AFOfbHF66i.pXPcuKfNuf.', 'SALES_STAFF'),
    (3, 3, 'warehouse', '$2a$10$fgh6V0IXP/YMLu0HhmZ.C.QHJVdVNTSd7f6SrKIyqKFUuuA9SQYd6', 'WAREHOUSE_STAFF');

-- 7. Suppliers (Migrated from DanhSachNhaCungCap.xlsx)
INSERT INTO suppliers (id, code, name, phone, address) VALUES
    (1, 'NCC01', 'ABC Shoes Co.',  '0909123456', '123 Lê Lợi, Q.1, TP.HCM'),
    (2, 'NCC02', 'XYZ Footwear',   '0911223344', '456 Trần Hưng Đạo, Q.5, TP.HCM'),
    (3, 'NCC03', 'ShoeMart',       '0933445566', '789 Nguyễn Trãi, Q.10, TP.HCM'),
    (4, 'NCC04', 'TopSneakers',    '0977888999', '12 CMT8, Q.3, TP.HCM'),
    (5, 'NCC05', 'Giày Việt',      '0909777666', '22 Võ Văn Tần, Q.1, TP.HCM');

-- 8. Customers (Migrated from inputDSKH.xlsx)
INSERT INTO customers (id, code, full_name, phone, address, loyalty_points, tier) VALUES
    (1, 'KH001', 'Nguyễn Lan',  '0945698712', '123 An Dương Vương, Q.5, TP.HCM',  22, 'STANDARD'),
    (2, 'KH002', 'Phạm Tuấn',   '0945698713', '456 Lê Lợi, Q.1, TP.HCM',         175, 'SILVER'),
    (3, 'KH003', 'Lê My',       '0945698722', '789 Trần Hưng Đạo, Q.5, TP.HCM',  520, 'GOLD'),
    (4, 'KH004', 'Võ Hùng',     '0945698733', '101 Nguyễn Trãi, Q.1, TP.HCM',     10, 'STANDARD');

-- 9. Active Promotions (Product-level & Order Voucher)
INSERT INTO promotions (id, code, name, scope, discount_type, discount_value, min_order_amount, max_discount_amount, usage_limit, used_count, start_date, end_date) VALUES
    (1, 'KM-NIKE10', 'Giảm 10% Sneaker Nike & Adidas', 'PRODUCT', 'PERCENT',      10.00,       0.00, 500000.00, NULL, 1, '2026-01-01 00:00:00', '2027-12-31 23:59:59'),
    (2, 'LOOPY50K',  'Voucher giảm 50K đơn từ 1 triệu', 'ORDER',  'FIXED_AMOUNT', 50000.00, 1000000.00, 50000.00, 100, 1, '2026-01-01 00:00:00', '2027-12-31 23:59:59');

INSERT INTO promotion_products (promotion_id, product_id) VALUES
    (1, 1),
    (1, 2);

-- 10. Sample Completed Purchase Order & Stock Movements
INSERT INTO purchase_orders (id, po_code, supplier_id, employee_id, total_amount, status, note, created_at, completed_at) VALUES
    (1, 'PN-20261227-001', 1, 3, 36350000.00, 'COMPLETED', 'Nhập lô đầu mùa cuối năm', '2026-12-27 09:00:00', '2026-12-27 09:30:00');

INSERT INTO purchase_order_items (purchase_order_id, variant_id, quantity, import_price, line_total) VALUES
    (1, 2, 15, 1650000.00, 24750000.00),
    (1, 7, 20,  580000.00, 11600000.00);

INSERT INTO stock_movements (variant_id, quantity_change, balance_after, movement_type, reference_code, note, created_by, created_at) VALUES
    (2, 15, 15, 'IMPORT', 'PN-20261227-001', 'Nhập kho theo phiếu PN-20261227-001', 3, '2026-12-27 09:30:00'),
    (7, 20, 20, 'IMPORT', 'PN-20261227-001', 'Nhập kho theo phiếu PN-20261227-001', 3, '2026-12-27 09:30:00');

-- 11. Sample Closed Cash Shift & Reconciled Orders
INSERT INTO cash_shifts (id, shift_code, employee_id, opening_cash, expected_cash, actual_cash, variance, status, opened_at, closed_at, note) VALUES
    (1, 'CA-20261228-001', 2, 2000000.00, 4250000.00, 4250000.00, 0.00, 'CLOSED', '2026-12-28 08:00:00', '2026-12-28 17:00:00', 'Chốt ca khớp két');

INSERT INTO orders (id, order_code, shift_id, customer_id, employee_id, promotion_id, subtotal, discount_amount, total_amount, payment_method, cash_received, change_amount, status, note, created_at) VALUES
    (1, 'HD-20261228-001', 1, 1, 2, NULL, 2500000.00, 250000.00, 2250000.00, 'CASH',          2500000.00, 250000.00, 'COMPLETED', 'Áp KM sản phẩm KM-NIKE10', '2026-12-28 10:15:00'),
    (2, 'HD-20261228-002', 1, 2, 2, 2,    1800000.00,  50000.00, 1750000.00, 'BANK_TRANSFER',       NULL,      NULL, 'COMPLETED', 'Thanh toán VietQR + Voucher LOOPY50K', '2026-12-28 14:40:00');

INSERT INTO order_items (order_id, variant_id, quantity, unit_price, cost_price_snapshot, discount_amount, line_total) VALUES
    (1, 2, 1, 2500000.00, 1650000.00, 250000.00, 2250000.00),
    (2, 7, 2,  900000.00,  580000.00,      0.00, 1800000.00);

INSERT INTO stock_movements (variant_id, quantity_change, balance_after, movement_type, reference_code, note, created_by, created_at) VALUES
    (2, -1, 14, 'SALE', 'HD-20261228-001', 'Bán hàng hóa đơn HD-20261228-001', 2, '2026-12-28 10:15:00'),
    (7, -2, 18, 'SALE', 'HD-20261228-002', 'Bán hàng hóa đơn HD-20261228-002', 2, '2026-12-28 14:40:00');

-- 12. Initial Audit Log
INSERT INTO audit_logs (actor_id, actor_username, action, entity_type, entity_id, old_value_json, new_value_json, created_at) VALUES
    (1, 'admin', 'SYSTEM_INIT', 'SYSTEM', 'v2.0', NULL, JSON_OBJECT('schemaVersion', '2', 'seedData', true), '2026-12-28 07:55:00');
