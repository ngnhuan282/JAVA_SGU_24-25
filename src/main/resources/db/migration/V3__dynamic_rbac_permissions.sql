-- ============================================================================
-- Loopy Shoe Store POS - Dynamic Fine-Grained RBAC Permission Matrix (v3.0)
-- Supports configurable VIEW / CREATE / UPDATE / DELETE per Role & Module
-- ============================================================================

CREATE TABLE role_permissions (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    role        ENUM('ADMIN', 'SALES_STAFF', 'WAREHOUSE_STAFF') NOT NULL,
    module_code VARCHAR(40) NOT NULL,
    can_view    BOOLEAN NOT NULL DEFAULT FALSE,
    can_create  BOOLEAN NOT NULL DEFAULT FALSE,
    can_update  BOOLEAN NOT NULL DEFAULT FALSE,
    can_delete  BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_role_permissions_role_module UNIQUE (role, module_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Default permission matrix: ADMIN (full access across all 12 modules)
INSERT INTO role_permissions (role, module_code, can_view, can_create, can_update, can_delete) VALUES
    ('ADMIN', 'DASHBOARD',  TRUE, TRUE, TRUE, TRUE),
    ('ADMIN', 'POS',        TRUE, TRUE, TRUE, TRUE),
    ('ADMIN', 'SHIFT',      TRUE, TRUE, TRUE, TRUE),
    ('ADMIN', 'CATALOG',    TRUE, TRUE, TRUE, TRUE),
    ('ADMIN', 'ORDERS',     TRUE, TRUE, TRUE, TRUE),
    ('ADMIN', 'PURCHASE',   TRUE, TRUE, TRUE, TRUE),
    ('ADMIN', 'SUPPLIER',   TRUE, TRUE, TRUE, TRUE),
    ('ADMIN', 'PROMOTION',  TRUE, TRUE, TRUE, TRUE),
    ('ADMIN', 'CUSTOMER',   TRUE, TRUE, TRUE, TRUE),
    ('ADMIN', 'STAFF',      TRUE, TRUE, TRUE, TRUE),
    ('ADMIN', 'AUDIT',      TRUE, TRUE, TRUE, TRUE),
    ('ADMIN', 'PERMISSION', TRUE, TRUE, TRUE, TRUE);

-- Default permission matrix: SALES_STAFF
INSERT INTO role_permissions (role, module_code, can_view, can_create, can_update, can_delete) VALUES
    ('SALES_STAFF', 'DASHBOARD',  TRUE,  FALSE, FALSE, FALSE),
    ('SALES_STAFF', 'POS',        TRUE,  TRUE,  FALSE, FALSE),
    ('SALES_STAFF', 'SHIFT',      TRUE,  TRUE,  TRUE,  FALSE),
    ('SALES_STAFF', 'CATALOG',    TRUE,  FALSE, FALSE, FALSE),
    ('SALES_STAFF', 'ORDERS',     TRUE,  FALSE, TRUE,  FALSE),
    ('SALES_STAFF', 'PURCHASE',   FALSE, FALSE, FALSE, FALSE),
    ('SALES_STAFF', 'SUPPLIER',   FALSE, FALSE, FALSE, FALSE),
    ('SALES_STAFF', 'PROMOTION',  TRUE,  FALSE, FALSE, FALSE),
    ('SALES_STAFF', 'CUSTOMER',   TRUE,  TRUE,  TRUE,  FALSE),
    ('SALES_STAFF', 'STAFF',      FALSE, FALSE, FALSE, FALSE),
    ('SALES_STAFF', 'AUDIT',      FALSE, FALSE, FALSE, FALSE),
    ('SALES_STAFF', 'PERMISSION', FALSE, FALSE, FALSE, FALSE);

-- Default permission matrix: WAREHOUSE_STAFF
INSERT INTO role_permissions (role, module_code, can_view, can_create, can_update, can_delete) VALUES
    ('WAREHOUSE_STAFF', 'DASHBOARD',  TRUE,  FALSE, FALSE, FALSE),
    ('WAREHOUSE_STAFF', 'POS',        FALSE, FALSE, FALSE, FALSE),
    ('WAREHOUSE_STAFF', 'SHIFT',      FALSE, FALSE, FALSE, FALSE),
    ('WAREHOUSE_STAFF', 'CATALOG',    TRUE,  TRUE,  TRUE,  TRUE),
    ('WAREHOUSE_STAFF', 'ORDERS',     TRUE,  FALSE, FALSE, FALSE),
    ('WAREHOUSE_STAFF', 'PURCHASE',   TRUE,  TRUE,  TRUE,  TRUE),
    ('WAREHOUSE_STAFF', 'SUPPLIER',   TRUE,  TRUE,  TRUE,  TRUE),
    ('WAREHOUSE_STAFF', 'PROMOTION',  TRUE,  FALSE, FALSE, FALSE),
    ('WAREHOUSE_STAFF', 'CUSTOMER',   TRUE,  FALSE, FALSE, FALSE),
    ('WAREHOUSE_STAFF', 'STAFF',      FALSE, FALSE, FALSE, FALSE),
    ('WAREHOUSE_STAFF', 'AUDIT',      FALSE, FALSE, FALSE, FALSE),
    ('WAREHOUSE_STAFF', 'PERMISSION', FALSE, FALSE, FALSE, FALSE);
