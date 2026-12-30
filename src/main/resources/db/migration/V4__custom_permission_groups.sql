-- ============================================================================
-- Loopy Shoe Store POS - Fully Dynamic Custom Permission Groups (v4.0)
-- Allows administrators to create, edit, and delete arbitrary custom roles/groups
-- with granular VIEW / CREATE / UPDATE / DELETE permissions per module,
-- and assign any account to any custom permission group.
-- ============================================================================

CREATE TABLE permission_groups (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    code        VARCHAR(50) NOT NULL,
    name        VARCHAR(120) NOT NULL,
    description VARCHAR(255) NULL,
    is_system   BOOLEAN NOT NULL DEFAULT FALSE,
    is_active   BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_permission_groups_code UNIQUE (code),
    CONSTRAINT uk_permission_groups_name UNIQUE (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE permission_group_items (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    group_id    BIGINT NOT NULL,
    module_code VARCHAR(40) NOT NULL,
    can_view    BOOLEAN NOT NULL DEFAULT FALSE,
    can_create  BOOLEAN NOT NULL DEFAULT FALSE,
    can_update  BOOLEAN NOT NULL DEFAULT FALSE,
    can_delete  BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_pgi_group_module UNIQUE (group_id, module_code),
    CONSTRAINT fk_pgi_group FOREIGN KEY (group_id) REFERENCES permission_groups (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE accounts
    ADD COLUMN permission_group_id BIGINT NULL AFTER role,
    ADD CONSTRAINT fk_accounts_permission_group FOREIGN KEY (permission_group_id) REFERENCES permission_groups (id);

-- 1. Seed 3 protected system groups + 2 realistic custom groups
INSERT INTO permission_groups (code, name, description, is_system, is_active) VALUES
    ('ADMIN',           'Quản trị viên',          'Toàn quyền quản trị hệ thống, cấu hình và phân quyền', TRUE,  TRUE),
    ('SALES_STAFF',     'Nhân viên bán hàng',     'Thu ngân POS, mở/chốt ca, chăm sóc khách hàng và đổi size', TRUE,  TRUE),
    ('WAREHOUSE_STAFF', 'Nhân viên kho',          'Quản lý danh mục sản phẩm, SKU, nhập kho và nhà cung cấp', TRUE,  TRUE),
    ('STORE_MANAGER',   'Cửa hàng trưởng',        'Giám sát bán hàng, duyệt hủy hóa đơn, quản lý kho và khuyến mãi', FALSE, TRUE),
    ('ACCOUNTANT',      'Kế toán / Kiểm soát',    'Xem báo cáo doanh thu, ca thu ngân, hóa đơn, phiếu nhập và kiểm toán', FALSE, TRUE);

-- 2. Migrate existing role_permissions for the 3 system groups
INSERT INTO permission_group_items (group_id, module_code, can_view, can_create, can_update, can_delete)
SELECT pg.id, rp.module_code, rp.can_view, rp.can_create, rp.can_update, rp.can_delete
FROM role_permissions rp
JOIN permission_groups pg ON pg.code = rp.role;

-- 3. Seed default matrix for STORE_MANAGER (custom group)
INSERT INTO permission_group_items (group_id, module_code, can_view, can_create, can_update, can_delete)
SELECT pg.id, m.module_code, m.can_view, m.can_create, m.can_update, m.can_delete
FROM permission_groups pg
JOIN (
    SELECT 'DASHBOARD'  AS module_code, TRUE  AS can_view, FALSE AS can_create, FALSE AS can_update, FALSE AS can_delete
    UNION ALL SELECT 'POS',        TRUE, TRUE,  TRUE,  FALSE
    UNION ALL SELECT 'SHIFT',      TRUE, TRUE,  TRUE,  FALSE
    UNION ALL SELECT 'CATALOG',    TRUE, TRUE,  TRUE,  TRUE
    UNION ALL SELECT 'ORDERS',     TRUE, FALSE, TRUE,  TRUE
    UNION ALL SELECT 'PURCHASE',   TRUE, TRUE,  TRUE,  TRUE
    UNION ALL SELECT 'SUPPLIER',   TRUE, TRUE,  TRUE,  FALSE
    UNION ALL SELECT 'PROMOTION',  TRUE, TRUE,  TRUE,  TRUE
    UNION ALL SELECT 'CUSTOMER',   TRUE, TRUE,  TRUE,  FALSE
    UNION ALL SELECT 'STAFF',      TRUE, FALSE, FALSE, FALSE
    UNION ALL SELECT 'AUDIT',      TRUE, FALSE, FALSE, FALSE
    UNION ALL SELECT 'PERMISSION', FALSE,FALSE, FALSE, FALSE
) m ON pg.code = 'STORE_MANAGER';

-- 4. Seed default matrix for ACCOUNTANT (custom group: read-only financial oversight)
INSERT INTO permission_group_items (group_id, module_code, can_view, can_create, can_update, can_delete)
SELECT pg.id, m.module_code, m.can_view, m.can_create, m.can_update, m.can_delete
FROM permission_groups pg
JOIN (
    SELECT 'DASHBOARD'  AS module_code, TRUE  AS can_view, FALSE AS can_create, FALSE AS can_update, FALSE AS can_delete
    UNION ALL SELECT 'POS',        FALSE,FALSE, FALSE, FALSE
    UNION ALL SELECT 'SHIFT',      TRUE, FALSE, FALSE, FALSE
    UNION ALL SELECT 'CATALOG',    TRUE, FALSE, FALSE, FALSE
    UNION ALL SELECT 'ORDERS',     TRUE, FALSE, FALSE, FALSE
    UNION ALL SELECT 'PURCHASE',   TRUE, FALSE, FALSE, FALSE
    UNION ALL SELECT 'SUPPLIER',   TRUE, FALSE, FALSE, FALSE
    UNION ALL SELECT 'PROMOTION',  TRUE, FALSE, FALSE, FALSE
    UNION ALL SELECT 'CUSTOMER',   TRUE, FALSE, FALSE, FALSE
    UNION ALL SELECT 'STAFF',      TRUE, FALSE, FALSE, FALSE
    UNION ALL SELECT 'AUDIT',      TRUE, FALSE, FALSE, FALSE
    UNION ALL SELECT 'PERMISSION', FALSE,FALSE, FALSE, FALSE
) m ON pg.code = 'ACCOUNTANT';

-- 5. Backfill all existing accounts to their matching permission group
UPDATE accounts a
JOIN permission_groups pg ON pg.code = a.role
SET a.permission_group_id = pg.id
WHERE a.permission_group_id IS NULL;
