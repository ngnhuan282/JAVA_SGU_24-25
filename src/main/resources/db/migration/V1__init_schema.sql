-- ============================================================================
-- Loopy Shoe Store POS - Initial Normalized Schema (v2.0)
-- Target DBMS: MySQL 8.4 (InnoDB, utf8mb4_unicode_ci, strict snake_case)
-- ============================================================================

CREATE TABLE brands (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    is_active   BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_brands_name UNIQUE (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE categories (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    is_active   BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_categories_name UNIQUE (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE products (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    code        VARCHAR(32) NOT NULL,
    name        VARCHAR(150) NOT NULL,
    brand_id    BIGINT NOT NULL,
    category_id BIGINT NOT NULL,
    material    VARCHAR(100) NULL,
    style       VARCHAR(100) NULL,
    description TEXT NULL,
    image_path  VARCHAR(255) NULL,
    is_active   BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_products_code UNIQUE (code),
    CONSTRAINT fk_products_brand FOREIGN KEY (brand_id) REFERENCES brands (id),
    CONSTRAINT fk_products_category FOREIGN KEY (category_id) REFERENCES categories (id),
    INDEX idx_products_name (name),
    INDEX idx_products_brand_category (brand_id, category_id, is_active)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE product_variants (
    id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
    product_id          BIGINT NOT NULL,
    sku                 VARCHAR(64) NOT NULL,
    barcode             VARCHAR(64) NOT NULL,
    color               VARCHAR(50) NOT NULL,
    size                INT NOT NULL,
    cost_price          DECIMAL(15, 2) NOT NULL DEFAULT 0.00,
    selling_price       DECIMAL(15, 2) NOT NULL,
    stock_quantity      INT NOT NULL DEFAULT 0,
    min_stock_threshold INT NOT NULL DEFAULT 5,
    version             BIGINT NOT NULL DEFAULT 0,
    is_active           BOOLEAN NOT NULL DEFAULT TRUE,
    created_at          DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_variants_sku UNIQUE (sku),
    CONSTRAINT uk_variants_barcode UNIQUE (barcode),
    CONSTRAINT uk_variants_product_color_size UNIQUE (product_id, color, size),
    CONSTRAINT fk_variants_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT chk_variants_size CHECK (size BETWEEN 20 AND 55),
    CONSTRAINT chk_variants_cost_price CHECK (cost_price >= 0),
    CONSTRAINT chk_variants_selling_price CHECK (selling_price >= 0),
    CONSTRAINT chk_variants_stock CHECK (stock_quantity >= 0),
    CONSTRAINT chk_variants_min_stock CHECK (min_stock_threshold >= 0),
    INDEX idx_variants_stock (stock_quantity, is_active),
    INDEX idx_variants_color_size (color, size)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE employees (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    code        VARCHAR(32) NOT NULL,
    full_name   VARCHAR(120) NOT NULL,
    phone       VARCHAR(20) NOT NULL,
    email       VARCHAR(120) NULL,
    base_salary DECIMAL(15, 2) NOT NULL DEFAULT 0.00,
    is_active   BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_employees_code UNIQUE (code),
    CONSTRAINT uk_employees_phone UNIQUE (phone),
    CONSTRAINT uk_employees_email UNIQUE (email),
    CONSTRAINT chk_employees_salary CHECK (base_salary >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE accounts (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    employee_id     BIGINT NOT NULL,
    username        VARCHAR(50) NOT NULL,
    password_hash   VARCHAR(100) NOT NULL,
    role            ENUM('ADMIN', 'SALES_STAFF', 'WAREHOUSE_STAFF') NOT NULL,
    failed_attempts INT NOT NULL DEFAULT 0,
    locked_until    DATETIME NULL,
    is_active       BOOLEAN NOT NULL DEFAULT TRUE,
    last_login_at   DATETIME NULL,
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_accounts_employee UNIQUE (employee_id),
    CONSTRAINT uk_accounts_username UNIQUE (username),
    CONSTRAINT fk_accounts_employee FOREIGN KEY (employee_id) REFERENCES employees (id),
    CONSTRAINT chk_accounts_failed_attempts CHECK (failed_attempts >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE audit_logs (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    actor_id        BIGINT NULL,
    actor_username  VARCHAR(50) NOT NULL,
    action          VARCHAR(64) NOT NULL,
    entity_type     VARCHAR(64) NOT NULL,
    entity_id       VARCHAR(64) NOT NULL,
    old_value_json  JSON NULL,
    new_value_json  JSON NULL,
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_audit_actor FOREIGN KEY (actor_id) REFERENCES accounts (id),
    INDEX idx_audit_entity (entity_type, entity_id),
    INDEX idx_audit_actor_date (actor_id, created_at),
    INDEX idx_audit_created_at (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE cash_shifts (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    shift_code      VARCHAR(40) NOT NULL,
    employee_id     BIGINT NOT NULL,
    opening_cash    DECIMAL(15, 2) NOT NULL DEFAULT 0.00,
    expected_cash   DECIMAL(15, 2) NULL,
    actual_cash     DECIMAL(15, 2) NULL,
    variance        DECIMAL(15, 2) NULL,
    status          ENUM('OPEN', 'CLOSED') NOT NULL DEFAULT 'OPEN',
    opened_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    closed_at       DATETIME NULL,
    note            VARCHAR(255) NULL,
    CONSTRAINT uk_shifts_code UNIQUE (shift_code),
    CONSTRAINT fk_shifts_employee FOREIGN KEY (employee_id) REFERENCES employees (id),
    CONSTRAINT chk_shifts_opening_cash CHECK (opening_cash >= 0),
    INDEX idx_shifts_emp_status (employee_id, status),
    INDEX idx_shifts_opened_at (opened_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE customers (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    code            VARCHAR(32) NOT NULL,
    full_name       VARCHAR(120) NOT NULL,
    phone           VARCHAR(20) NOT NULL,
    address         VARCHAR(255) NULL,
    loyalty_points  INT NOT NULL DEFAULT 0,
    tier            ENUM('STANDARD', 'SILVER', 'GOLD') NOT NULL DEFAULT 'STANDARD',
    is_active       BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_customers_code UNIQUE (code),
    CONSTRAINT uk_customers_phone UNIQUE (phone),
    CONSTRAINT chk_customers_points CHECK (loyalty_points >= 0),
    INDEX idx_customers_name (full_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE suppliers (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    code        VARCHAR(32) NOT NULL,
    name        VARCHAR(150) NOT NULL,
    phone       VARCHAR(20) NOT NULL,
    address     VARCHAR(255) NULL,
    is_active   BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_suppliers_code UNIQUE (code),
    CONSTRAINT uk_suppliers_phone UNIQUE (phone)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE promotions (
    id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
    code                VARCHAR(40) NOT NULL,
    name                VARCHAR(150) NOT NULL,
    scope               ENUM('PRODUCT', 'ORDER') NOT NULL,
    discount_type       ENUM('PERCENT', 'FIXED_AMOUNT') NOT NULL,
    discount_value      DECIMAL(15, 2) NOT NULL,
    min_order_amount    DECIMAL(15, 2) NOT NULL DEFAULT 0.00,
    max_discount_amount DECIMAL(15, 2) NULL,
    usage_limit         INT NULL,
    used_count          INT NOT NULL DEFAULT 0,
    start_date          DATETIME NOT NULL,
    end_date            DATETIME NOT NULL,
    is_active           BOOLEAN NOT NULL DEFAULT TRUE,
    created_at          DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_promotions_code UNIQUE (code),
    CONSTRAINT chk_promotions_value CHECK (discount_value > 0),
    CONSTRAINT chk_promotions_min_order CHECK (min_order_amount >= 0),
    CONSTRAINT chk_promotions_used_count CHECK (used_count >= 0),
    CONSTRAINT chk_promotions_dates CHECK (end_date > start_date),
    INDEX idx_promo_active_dates (is_active, scope, start_date, end_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE promotion_products (
    promotion_id    BIGINT NOT NULL,
    product_id      BIGINT NOT NULL,
    PRIMARY KEY (promotion_id, product_id),
    CONSTRAINT fk_pp_promotion FOREIGN KEY (promotion_id) REFERENCES promotions (id) ON DELETE CASCADE,
    CONSTRAINT fk_pp_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE orders (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_code      VARCHAR(40) NOT NULL,
    shift_id        BIGINT NULL,
    customer_id     BIGINT NULL,
    employee_id     BIGINT NOT NULL,
    promotion_id    BIGINT NULL,
    subtotal        DECIMAL(15, 2) NOT NULL,
    discount_amount DECIMAL(15, 2) NOT NULL DEFAULT 0.00,
    total_amount    DECIMAL(15, 2) NOT NULL,
    payment_method  ENUM('CASH', 'BANK_TRANSFER', 'CARD') NOT NULL DEFAULT 'CASH',
    cash_received   DECIMAL(15, 2) NULL,
    change_amount   DECIMAL(15, 2) NULL,
    status          ENUM('COMPLETED', 'CANCELLED', 'RETURNED') NOT NULL DEFAULT 'COMPLETED',
    note            VARCHAR(255) NULL,
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_orders_code UNIQUE (order_code),
    CONSTRAINT fk_orders_shift FOREIGN KEY (shift_id) REFERENCES cash_shifts (id),
    CONSTRAINT fk_orders_customer FOREIGN KEY (customer_id) REFERENCES customers (id),
    CONSTRAINT fk_orders_employee FOREIGN KEY (employee_id) REFERENCES employees (id),
    CONSTRAINT fk_orders_promotion FOREIGN KEY (promotion_id) REFERENCES promotions (id),
    CONSTRAINT chk_orders_subtotal CHECK (subtotal >= 0),
    CONSTRAINT chk_orders_discount CHECK (discount_amount >= 0),
    CONSTRAINT chk_orders_total CHECK (total_amount >= 0),
    INDEX idx_orders_created_status (created_at, status),
    INDEX idx_orders_shift (shift_id),
    INDEX idx_orders_customer (customer_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE order_items (
    id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id            BIGINT NOT NULL,
    variant_id          BIGINT NOT NULL,
    quantity            INT NOT NULL,
    unit_price          DECIMAL(15, 2) NOT NULL,
    cost_price_snapshot DECIMAL(15, 2) NOT NULL,
    discount_amount     DECIMAL(15, 2) NOT NULL DEFAULT 0.00,
    line_total          DECIMAL(15, 2) NOT NULL,
    CONSTRAINT uk_order_items_order_variant UNIQUE (order_id, variant_id),
    CONSTRAINT fk_order_items_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT fk_order_items_variant FOREIGN KEY (variant_id) REFERENCES product_variants (id),
    CONSTRAINT chk_order_items_qty CHECK (quantity > 0),
    CONSTRAINT chk_order_items_unit_price CHECK (unit_price >= 0),
    CONSTRAINT chk_order_items_cost_price CHECK (cost_price_snapshot >= 0),
    CONSTRAINT chk_order_items_discount CHECK (discount_amount >= 0),
    CONSTRAINT chk_order_items_line_total CHECK (line_total >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE purchase_orders (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    po_code         VARCHAR(40) NOT NULL,
    supplier_id     BIGINT NOT NULL,
    employee_id     BIGINT NOT NULL,
    total_amount    DECIMAL(15, 2) NOT NULL DEFAULT 0.00,
    status          ENUM('DRAFT', 'COMPLETED', 'CANCELLED') NOT NULL DEFAULT 'DRAFT',
    note            VARCHAR(255) NULL,
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at    DATETIME NULL,
    updated_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_po_code UNIQUE (po_code),
    CONSTRAINT fk_po_supplier FOREIGN KEY (supplier_id) REFERENCES suppliers (id),
    CONSTRAINT fk_po_employee FOREIGN KEY (employee_id) REFERENCES employees (id),
    CONSTRAINT chk_po_total CHECK (total_amount >= 0),
    INDEX idx_po_created_status (created_at, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE purchase_order_items (
    id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
    purchase_order_id   BIGINT NOT NULL,
    variant_id          BIGINT NOT NULL,
    quantity            INT NOT NULL,
    import_price        DECIMAL(15, 2) NOT NULL,
    line_total          DECIMAL(15, 2) NOT NULL,
    CONSTRAINT uk_po_items_po_variant UNIQUE (purchase_order_id, variant_id),
    CONSTRAINT fk_po_items_po FOREIGN KEY (purchase_order_id) REFERENCES purchase_orders (id) ON DELETE CASCADE,
    CONSTRAINT fk_po_items_variant FOREIGN KEY (variant_id) REFERENCES product_variants (id),
    CONSTRAINT chk_po_items_qty CHECK (quantity > 0),
    CONSTRAINT chk_po_items_price CHECK (import_price >= 0),
    CONSTRAINT chk_po_items_total CHECK (line_total >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE stock_movements (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    variant_id      BIGINT NOT NULL,
    quantity_change INT NOT NULL,
    balance_after   INT NOT NULL,
    movement_type   ENUM('IMPORT', 'SALE', 'ORDER_CANCEL', 'SIZE_EXCHANGE_IN', 'SIZE_EXCHANGE_OUT', 'ADJUSTMENT') NOT NULL,
    reference_code  VARCHAR(64) NOT NULL,
    note            VARCHAR(255) NULL,
    created_by      BIGINT NOT NULL,
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_sm_variant FOREIGN KEY (variant_id) REFERENCES product_variants (id),
    CONSTRAINT fk_sm_employee FOREIGN KEY (created_by) REFERENCES employees (id),
    CONSTRAINT chk_sm_balance CHECK (balance_after >= 0),
    INDEX idx_stock_variant_date (variant_id, created_at),
    INDEX idx_stock_ref (reference_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
