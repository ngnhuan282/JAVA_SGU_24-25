# Loopy Shoe Store POS — Desktop Retail & Inventory Management System

[![CI Build & Test](https://github.com/ngnhuan282/JAVA_SGU_24-25/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/ngnhuan282/JAVA_SGU_24-25/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21%20LTS-007396?logo=openjdk&logoColor=white)
![MySQL 8.4](https://img.shields.io/badge/MySQL-8.4%20Docker-4479A1?logo=mysql&logoColor=white)
![Flyway](https://img.shields.io/badge/Flyway-Migrations-CC0200?logo=flyway&logoColor=white)
![FlatLaf](https://img.shields.io/badge/UI-FlatLaf%20%2B%20SVG-1677C8)
![Testcontainers](https://img.shields.io/badge/Tests-55%20JUnit5%20%2B%20Testcontainers-22C55E)

A modern **Java 21 Desktop POS & Shoe Retail Inventory Management MVP** engineered with **Pure JDBC (`PreparedStatement`)**, **HikariCP**, **custom `ThreadLocal<Connection>` ACID transactions**, **pessimistic row-level concurrency locking (`SELECT ... FOR UPDATE OF v`)**, **Flyway migrations**, **Dockerized MySQL 8.4**, and a **clean HiDPI FlatLaf + Vector SVG Swing UI**.

> **Project Evolution**: Originally built as a 2nd-year university coursework project (preserved intact on branch [`legacy-swing`](https://github.com/ngnhuan282/JAVA_SGU_24-25/tree/legacy-swing)), this codebase was completely re-architected on [`refactor/mvp-v2`](https://github.com/ngnhuan282/JAVA_SGU_24-25/tree/refactor/mvp-v2) to demonstrate core backend & desktop engineering fundamentals without hiding behind ORM/framework magic.

---

## Key Engineering Highlights

| Area | What Was Built |
| :--- | :--- |
| **Pure JDBC & Custom ACID Engine** | Zero ORM — custom [`TransactionManager`](src/main/java/com/loopy/shoestore/db/TransactionManager.java) binding JDBC `Connection` via `ThreadLocal` with nested transaction participation, automatic commit/rollback, and [`JdbcHelper`](src/main/java/com/loopy/shoestore/repository/JdbcHelper.java) parameterized query abstractions (100% SQL-injection proof). |
| **Concurrency & Oversell Prevention** | Deadlock-free ascending `variant_id` row locking (`SELECT ... FOR UPDATE OF v`) + atomic conditional decrement (`UPDATE ... WHERE stock_quantity >= ?`) + MySQL `CHECK (stock_quantity >= 0)`. Verified with a **5-thread Testcontainers concurrency stress test** competing for the last 2 pairs of shoes. |
| **Shoe-Retail Domain Modeling** | Normalized **20-table `snake_case` schema** (`DECIMAL(15,2)` currency, zero `FLOAT`/`DOUBLE` drift) separating Shoe Models (`products`) from **Size × Color SKUs** (`product_variants`), product image management (`ProductImageStorage`), bulk matrix SKU generation, same-model **Shoe Size Exchange**, and **Weighted-Average Cost Price** calculation. |
| **True Gross Profit Analytics** | Snapshots `cost_price_snapshot` on every `order_items` row and runs MySQL 8.4 `WITH RECURSIVE` CTEs separating `sales_agg`, `cogs_agg`, and `po_agg` to eliminate Cartesian join inflation bugs in daily/monthly revenue & gross profit reports. |
| **Real-World POS & Store Ops** | High-speed barcode/SKU checkout (`F2`/`F4`/`F6`/`F9`/`ESC`), **Hold/Resume Cart**, offline **EMVCo Napas 247 VietQR** (CRC16-CCITT + ZXing), **Cashier Shift Open/Close & Drawer Reconciliation**, **Code128 Shoebox Barcode Labels**, and **monochrome print-ready OpenPDF invoices/receipts** with embedded Vietnamese TTF fonts. |
| **Security & Dynamic RBAC** | `jBCrypt` salted password hashing, database-driven **Custom Permission Groups** (`permission_groups` + `permission_group_items`: create/edit/delete arbitrary custom roles with configurable `VIEW / CREATE / UPDATE / DELETE` per module and assign to any account), **Brute-Force Lockout** (5 failed attempts → 15-minute lock + Admin unlock), and **JSON before/after Audit Logs** (`audit_logs`). |
| **Modern Desktop UX** | Responsive FlatLaf + `MigLayout` white-card interface powered by **37 HiDPI Vector SVG icons** (`FlatSVGIcon`), pagination across every module (`10/15/20/50` rows/page), non-blocking `SwingWorker` (`AsyncTask`), in-process `AppEventBus` reactive refreshes, unified modal dialogs, and double-click row editing. |
| **Zero-Install DevOps & CI** | One-command Docker Compose (`mysql:8.4` + `adminer:4`), automatic Flyway schema + demo data migration on startup, Maven Wrapper (`mvnw`), GitHub Actions CI running **55 JUnit 5 + Mockito + Testcontainers MySQL 8.4 tests**, and a JDK 21 `jpackage` Windows `.exe` script. |

---

## System Architecture

```mermaid
flowchart TB
    subgraph UI["Presentation Layer (Java Swing + FlatLaf 3.5 + 37 Vector SVGs)"]
        Login["LoginFrame"]
        Shell["MainFrame (RBAC White Sidebar)"]
        Panels["12 Feature Panels: Dashboard, POS, Shift, Catalog, Orders, Purchase, Suppliers, Promo, Customers, Staff, Audit"]
        Async["AsyncTask (SwingWorker) & AppEventBus"]
        Login --> Shell --> Panels
        Panels <--> Async
    end

    subgraph SVC["Service & Reporting Layer (Manual DI via AppContext)"]
        Auth["AuthService (BCrypt + Brute-Force Lockout)"]
        Core["OrderService • PurchaseOrderService • ShiftService • PromotionService"]
        Master["CatalogService • CustomerService • SupplierService • StaffService • AuditService"]
        Reports["ReportService • PdfReportService • BarcodeLabelService • VietQrGenerator • ExcelService"]
        Tx["TransactionManager (ThreadLocal&lt;Connection&gt;)"]
        Session["SessionContext (RBAC Enforcement)"]
    end

    subgraph REPO["Pure JDBC Persistence Layer"]
        Helper["JdbcHelper + RowMapper (PreparedStatement)"]
        Repos["14 Repositories (FOR UPDATE OF v • WITH RECURSIVE CTEs)"]
    end

    subgraph INFRA["Infrastructure"]
        Hikari["HikariCP Connection Pool"]
        Flyway["Flyway Migrator (V1 Schema + V2 Seed)"]
        MySQL[("Docker MySQL 8.4 (InnoDB, utf8mb4)")]
    end

    Async --> Auth & Core & Master & Reports
    Auth & Core & Master --> Session
    Core & Master --> Tx
    Core & Master & Reports --> Repos
    Repos --> Helper --> Tx --> Hikari --> MySQL
    Flyway --> MySQL
```

---

## Database Schema (20 Normalized Tables)

Managed automatically via Flyway ([`V1__init_schema.sql`](src/main/resources/db/migration/V1__init_schema.sql), [`V2__seed_demo_data.sql`](src/main/resources/db/migration/V2__seed_demo_data.sql), [`V3__dynamic_rbac_permissions.sql`](src/main/resources/db/migration/V3__dynamic_rbac_permissions.sql), & [`V4__custom_permission_groups.sql`](src/main/resources/db/migration/V4__custom_permission_groups.sql)):

```mermaid
erDiagram
    brands ||--o{ products : categorizes
    categories ||--o{ products : classifies
    products ||--o{ product_variants : "has Size x Color SKUs"
    products ||--o{ promotion_products : "targeted by"
    promotions ||--o{ promotion_products : includes

    employees ||--|| accounts : owns
    accounts ||--o{ audit_logs : records
    employees ||--o{ cash_shifts : operates
    employees ||--o{ orders : processes
    employees ||--o{ purchase_orders : creates
    employees ||--o{ stock_movements : performs

    customers ||--o{ orders : places
    cash_shifts ||--o{ orders : tracks
    promotions ||--o{ orders : "voucher applied"
    orders ||--o{ order_items : contains
    product_variants ||--o{ order_items : sold_as

    suppliers ||--o{ purchase_orders : supplies
    purchase_orders ||--o{ purchase_order_items : contains
    product_variants ||--o{ purchase_order_items : restocked_as
    product_variants ||--o{ stock_movements : ledger_history
```

---

## Quick Start (2 Steps)

### Prerequisites
- **Docker Desktop** (for MySQL 8.4 + Adminer)
- **JDK 21** (Maven Wrapper `mvnw` / `mvnw.cmd` is included — no global Maven install needed)

### Step 1: Start MySQL 8.4 & Adminer via Docker Compose
```powershell
copy .env.example .env
docker compose up -d
```
- **MySQL 8.4** runs on `localhost:3307` (avoids conflicts with local MySQL/XAMPP on `3306`).
- **Adminer Web UI** runs on `http://localhost:8081` (Server: `mysql`, DB: `loopy_shoe_store`, User: `loopy_user`).

### Step 2: Build, Test & Launch the Desktop App
```powershell
# Run all 48 unit + Testcontainers integration tests and build Fat JAR
.\mvnw.cmd package

# Launch the Desktop POS application (Flyway auto-migrates V1 & V2 on first boot)
java -jar target\loopy-shoe-pos.jar
```

> **Optional: Load Rich Demo Dataset (30+ rows per table across all 17 tables)**:
> ```powershell
> .\scripts\apply-rich-seed.ps1
> # Applies sample-data/seed-rich-demo-data.sql (idempotent, spans Oct–Dec 2026 for live Dashboard charts)
> ```

> **Quick CLI bootstrap check** (verifies DB connectivity & Flyway without opening GUI):
> ```powershell
> java -jar target\loopy-shoe-pos.jar --verify-only
> ```

### Optional: Package as a Portable Windows `.exe` (`jpackage`)
```powershell
.\scripts\build-exe.ps1
# Output: target\dist\LoopyShoePOS\LoopyShoePOS.exe (self-contained with bundled JRE)
```

---

## Demo Accounts & Role Permissions (RBAC)

Seeded automatically by [`V2__seed_demo_data.sql`](src/main/resources/db/migration/V2__seed_demo_data.sql) (BCrypt hashed):

| Username | Password | Role | Accessible Modules |
| :--- | :--- | :--- | :--- |
| `admin` | `admin123` | **ADMIN** | Full access: Dashboard, POS, Shifts, Products, Orders (incl. Cancel), Purchase Orders, Suppliers, Promotions, Customers, Staff/RBAC, Audit Logs |
| `sales` | `sales123` | **SALES_STAFF** | Dashboard, POS Checkout, Cash Shifts, View Products, Orders & Size Exchange, Promotions (read-only), Customers |
| `warehouse` | `warehouse123` | **WAREHOUSE_STAFF** | Dashboard, Products/SKU Matrix/Excel Import, View Orders, Purchase Orders & Stock Card, Suppliers, Promotions (read-only), Customers (read-only) |

---

## POS Keyboard Shortcuts & UX Conventions

| Shortcut / Gesture | Action |
| :--- | :--- |
| `F2` | Focus Barcode / SKU scanner input on POS |
| `F4` | Hold / Park current shopping cart (`Treo đơn`) |
| `F6` | Resume a held shopping cart (`Mở đơn treo`) |
| `F9` | Checkout & generate invoice / VietQR (`Thanh toán`) |
| `ESC` | Clear current POS cart (or close active modal dialog) |
| **Double-Click Row** | Quick-add shoe in POS; Quick-Edit in Catalog, Promotions, Customers, Suppliers, Staff; Size Exchange in Order Details; Detail Viewer in Shifts & Audit Logs |

---

## Automated Test Suite (48 Tests)

Run the entire suite anytime (requires Docker running for Testcontainers MySQL 8.4):
```powershell
.\mvnw.cmd test
```

| Test Class | Scope & Verification |
| :--- | :--- |
| `DatabaseMigrationTest` *(Testcontainers)* | Validates Flyway `V1` + `V2` against clean MySQL 8.4, checks all 17 tables & seed integrity |
| `Phase1MasterDataTest` *(Testcontainers)* | End-to-end Brand/Category/Product/Bulk SKU matrix, Auth brute-force lock, Staff, Customer, Supplier |
| `Phase2TransactionsTest` *(Testcontainers)* | ACID rollback on mid-transaction failure, **5-thread concurrent checkout for 2 remaining pairs** (exactly 2 succeed, 3 `InsufficientStockException`, final stock `0`), Shoe Size Exchange, Weighted-Average Cost PO, Cash Shift reconciliation |
| `Phase3ReportsAndExportsTest` *(Testcontainers)* | CTE Gross Profit accuracy (no Cartesian join duplication), Monochrome PDF Invoice/PO/Shift generation, Code128 Barcode PDF, Excel export & per-row validated import |
| `AuthServiceTest`, `CatalogServiceTest`, `CustomerServiceTest`, `PromotionServiceTest`, `ShiftServiceTest`, `StaffServiceTest` | Fast JUnit 5 + Mockito business rule & RBAC unit tests |
| `TransactionManagerTest`, `AppConfigTest`, `VietQrGeneratorTest`, `UiSvgIconTest` | JDBC `ThreadLocal` tx semantics, EMVCo CRC16-CCITT VietQR payload verification, and headless HiDPI rendering validation of all 37 SVG icons |

---

## Project Structure

```text
├── .github/workflows/ci.yml        # GitHub Actions CI (Java 21 + Testcontainers MySQL 8.4)
├── docker-compose.yml              # MySQL 8.4 (port 3307) + Adminer (port 8081)
├── pom.xml                         # Maven 21 + Shade Fat JAR configuration
├── scripts/build-exe.ps1           # JDK 21 jpackage Windows packaging script
└── src/
    ├── main/
    │   ├── java/com/loopy/shoestore/
    │   │   ├── Main.java           # Entry point (--verify-only CLI & FlatLaf GUI boot)
    │   │   ├── common/             # Exceptions, PageResult, ValidationUtils
    │   │   ├── config/             # AppConfig (.env), AppContext (Manual DI), SessionContext
    │   │   ├── db/                 # DatabaseManager (HikariCP), TransactionManager, FlywayMigrator
    │   │   ├── domain/             # Immutable Java 21 records & domain enums
    │   │   ├── event/              # In-process AppEventBus & domain events
    │   │   ├── repository/         # 14 Pure JDBC repositories + JdbcHelper
    │   │   ├── service/            # 11 Transactional business services
    │   │   ├── report/             # Monochrome OpenPDF, Code128 Labels, VietQR, Apache POI Excel
    │   │   └── ui/                 # FlatLaf white-card screens, StyledDialog, UiUtils (SVG kit)
    │   └── resources/
    │       ├── db/migration/       # V1__init_schema.sql, V2__seed_demo_data.sql
    │       ├── fonts/              # Embedded Vietnamese UTF-8 TTF fonts for PDF
    │       └── svg/                # 37 crisp HiDPI vector SVG icons
    └── test/java/com/loopy/shoestore/
        └── ...                     # 14 unit & Testcontainers integration test classes (48 tests)
```

---

## Refactoring Comparison (`legacy-swing` vs `refactor/mvp-v2`)

| Dimension | Legacy Coursework (`legacy-swing`) | Refactored MVP (`refactor/mvp-v2`) |
| :--- | :--- | :--- |
| **Build & Dependencies** | Eclipse project + 30+ committed `.jar` binaries | Maven 3 + Wrapper + Shade Fat JAR + `jpackage` `.exe` |
| **Database Setup** | Manual XAMPP/MySQL + raw SQL script | Docker Compose MySQL 8.4 + Flyway auto-migrations |
| **SQL & Security** | String-concatenated SQL, plaintext passwords | 100% `PreparedStatement`, HikariCP, BCrypt, Brute-force lock, RBAC, Audit Logs |
| **Transactions & Concurrency** | Auto-commit single statements, race conditions | Custom `ThreadLocal` ACID `TransactionManager` + `FOR UPDATE OF v` row locks |
| **Shoe Inventory Model** | Flat `SanPham` row per size/color | Normalized `products` → `product_variants` (Size × Color matrix) + `stock_movements` |
| **Reports & Printing** | Hardcoded dashboard metrics, broken join queries | Live CTE Gross Profit analytics, Monochrome print-ready PDFs, VietQR, Code128 Barcodes, Excel |
| **UI & UX** | Fixed-coordinate Swing, stretched low-res PNGs | FlatLaf + `MigLayout`, 37 crisp vector SVGs, `SwingWorker` async tasks, double-click editing |
| **Testing & CI** | 0 automated tests | **48 automated tests** (JUnit 5 + Mockito + Testcontainers MySQL 8.4) + GitHub Actions CI |
