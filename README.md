# Loopy Shoe Store POS — Hệ thống Quản lý Bán Giày & Kho Hàng Nội Bộ

[![CI Build & Test](https://github.com/ngnhuan282/JAVA_SGU_24-25/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/ngnhuan282/JAVA_SGU_24-25/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21%20LTS-007396?logo=openjdk&logoColor=white)
![MySQL 8.4](https://img.shields.io/badge/MySQL-8.4%20Docker-4479A1?logo=mysql&logoColor=white)
![Flyway](https://img.shields.io/badge/Flyway-Schema%20v4-CC0200?logo=flyway&logoColor=white)
![FlatLaf](https://img.shields.io/badge/UI-FlatLaf%20%2B%2037%20SVG-1677C8)
![Testcontainers](https://img.shields.io/badge/Tests-55%20JUnit5%20%2B%20Testcontainers-22C55E)

Ứng dụng **Desktop POS & Quản lý kho bán lẻ giày dép** xây dựng bằng **Java 21**, **Pure JDBC (`PreparedStatement`)**, **HikariCP**, **ACID Transaction Manager tự thiết kế (`ThreadLocal<Connection>`)**, **Khóa bi quan cấp dòng (`SELECT ... FOR UPDATE OF v`)**, **Flyway Migrations**, **Docker MySQL 8.4**, và giao diện hiện đại **FlatLaf + 37 Vector SVG**.

> **Hành trình nâng cấp dự án**: Xuất phát từ đồ án môn học Java năm 2 (được giữ nguyên trạng tại nhánh [`legacy-swing`](https://github.com/ngnhuan282/JAVA_SGU_24-25/tree/legacy-swing)), toàn bộ hệ thống đã được tái cấu trúc toàn diện trên nhánh [`main`](https://github.com/ngnhuan282/JAVA_SGU_24-25) nhằm làm rõ nền tảng kỹ thuật Backend & Desktop (ACID, Concurrency, chuẩn hóa SQL, bảo mật, kiểm thử tích hợp thực tế) mà không phụ thuộc vào ORM/framework ẩn.

---

## Giao diện ứng dụng thực tế

### 1. Màn hình Đăng nhập (BCrypt & Chống Brute-Force)
<p align="center">
  <img src="docs/screenshots/01-login.png" alt="Màn hình đăng nhập Loopy Shoe Store POS" width="82%" />
</p>

### 2. Trang chủ & Thống kê Doanh thu / Lợi nhuận gộp thực tế
Hiển thị 4 thẻ KPI theo thời gian thực, biểu đồ cột **Doanh thu vs. Lợi nhuận gộp** (tính chuẩn bằng SQL CTE, không nhân bản dòng), bảng **Top 5 mẫu giày bán chạy** và **Cảnh báo tồn kho tối thiểu**.
<p align="center">
  <img src="docs/screenshots/02-dashboard.png" alt="Trang chủ và Thống kê Doanh thu Lợi nhuận" width="100%" />
</p>

### 3. Màn hình Bán hàng POS (Quét mã vạch, Treo đơn, Ảnh xem trước & VietQR)
Hỗ trợ quét mã vạch/SKU siêu tốc (`F2`), xem trước ảnh đôi giày đang chọn, tự động tính giảm giá theo sản phẩm & mã Voucher, treo/khôi phục giỏ hàng (`F4`/`F6`), thanh toán tiền mặt / chuyển khoản **VietQR offline** / thẻ (`F9`).
<p align="center">
  <img src="docs/screenshots/03-pos.png" alt="Màn hình bán hàng POS" width="100%" />
</p>

### 4. Quản lý Sản phẩm, Ảnh giày & Kho biến thể SKU (Size × Màu)
Hiển thị ảnh thu nhỏ sản phẩm ngay trên bảng, lọc đa điều kiện (Thương hiệu, Loại giày, Size, Trạng thái, Sắp hết hàng), **sinh nhanh ma trận biến thể Size × Màu**, in tem mã vạch hộp giày Code128, nhập/xuất Excel và phân trang mượt mà.
<p align="center">
  <img src="docs/screenshots/04-catalog.png" alt="Quản lý sản phẩm và kho SKU" width="100%" />
</p>

### 5. Quản lý Hóa đơn & Nghiệp vụ Đổi Size Giày
Theo dõi toàn bộ hóa đơn, tính **lợi nhuận gộp trên từng dòng sản phẩm** (nhờ snapshot giá vốn tại thời điểm bán), hỗ trợ **Đổi size cùng mẫu cùng giá** nguyên tử (tự động cộng/trừ tồn kho + ghi thẻ kho) và xuất hóa đơn PDF đen trắng chuẩn in.
<p align="center">
  <img src="docs/screenshots/05-orders.png" alt="Quản lý hóa đơn và đổi size giày" width="100%" />
</p>

### 6. Quản lý Phiếu nhập kho & Giá vốn Bình quân gia quyền
Hỗ trợ quy trình Nhập kho theo trạng thái (`DRAFT` → `COMPLETED` / `CANCELLED`), sửa phiếu nháp trực tiếp, tự động cập nhật tồn kho + tính lại **Giá vốn bình quân gia quyền** khi hoàn tất, kèm sổ **Thẻ kho (`stock_movements`)** và xuất phiếu nhập PDF.
<p align="center">
  <img src="docs/screenshots/06-purchase.png" alt="Quản lý phiếu nhập kho" width="100%" />
</p>

### 7. Phân quyền động linh hoạt (Custom Permission Groups)
Cho phép Quản trị viên **Thêm / Sửa / Xóa không giới hạn nhóm quyền tùy chỉnh** (ví dụ: *Cửa hàng trưởng*, *Kế toán / Kiểm soát*, *Thực tập sinh Marketing*...), sao chép nhanh bộ quyền từ nhóm mẫu và cấu hình chi tiết **`Xem / Thêm / Sửa / Xóa`** cho cả 12 phân hệ, áp dụng tức thì từ tầng Service đến giao diện.
<p align="center">
  <img src="docs/screenshots/07-permission.png" alt="Phân quyền động Custom Permission Groups" width="100%" />
</p>

### 8. Quản lý Nhân viên & Tài khoản đăng nhập
Tách biệt hồ sơ nhân viên và tài khoản hệ thống; gán trực tiếp tài khoản vào bất kỳ **nhóm quyền Hệ thống hoặc Tùy chỉnh** nào, hỗ trợ mở khóa tài khoản bị brute-force, đặt lại mật khẩu và Xóa thông minh (xóa cứng bản ghi chưa phát sinh giao dịch, vô hiệu hóa bản ghi đã có lịch sử).
<p align="center">
  <img src="docs/screenshots/08-staff.png" alt="Quản lý nhân viên và tài khoản" width="100%" />
</p>

---

## Điểm nhấn kỹ thuật nổi bật

| Hạng mục | Giải pháp đã triển khai |
| :--- | :--- |
| **Pure JDBC & Custom ACID Engine** | Không dùng ORM — tự xây dựng [`TransactionManager`](src/main/java/com/loopy/shoestore/db/TransactionManager.java) gắn JDBC `Connection` theo `ThreadLocal` hỗ trợ tham gia transaction lồng nhau, tự động commit/rollback và [`JdbcHelper`](src/main/java/com/loopy/shoestore/repository/JdbcHelper.java) dùng 100% `PreparedStatement` chống SQL Injection. |
| **Chống bán âm kho & Xử lý đồng thời** | Khóa dòng theo thứ tự `variant_id` tăng dần chống deadlock (`SELECT ... FOR UPDATE OF v`) + trừ kho có điều kiện nguyên tử (`UPDATE ... WHERE stock_quantity >= ?`) + ràng buộc tầng DB `CHECK (stock_quantity >= 0)`. Đã kiểm chứng bằng **Stress Test 5 luồng đồng thời** cùng mua 2 đôi giày cuối cùng trên Testcontainers MySQL 8.4. |
| **Mô hình nghiệp vụ ngành Giày dép** | Chuẩn hóa **20 bảng `snake_case`** (`DECIMAL(15,2)` cho tiền tệ, loại bỏ sai số dấu phẩy động), tách Mẫu giày (`products`) và **Biến thể Size × Màu (`product_variants`)**, quản lý **ảnh sản phẩm (`ProductImageStorage`)**, sinh ma trận SKU hàng loạt, **Đổi size giày** nguyên tử và tính **Giá vốn bình quân gia quyền** khi nhập kho. |
| **Báo cáo Lợi nhuận gộp chính xác** | Lưu `cost_price_snapshot` trên từng `order_items` và sử dụng MySQL 8.4 `WITH RECURSIVE` CTE tách riêng `sales_agg`, `cogs_agg`, `po_agg` để loại bỏ hoàn toàn lỗi nhân bản dữ liệu do Cartesian join. |
| **POS & Vận hành cửa hàng thực tế** | Quét mã vạch/SKU nhanh (`F2`/`F4`/`F6`/`F9`/`ESC`), **Treo/Khôi phục đơn**, tạo mã **VietQR Napas 247 chuẩn EMVCo** offline (CRC16-CCITT + ZXing), **Mở/Chốt ca thu ngân & đối soát két tiền**, in **Tem mã vạch hộp giày Code128** và xuất **PDF đen trắng chuẩn in** nhúng font TTF tiếng Việt. |
| **Bảo mật & Phân quyền động (RBAC v4)** | Mã hóa mật khẩu `jBCrypt`, **Khóa tài khoản chống Brute-Force** (sai 5 lần → khóa 15 phút + Admin mở khóa), **Nhóm quyền tùy chỉnh không giới hạn** (`permission_groups` + `permission_group_items` với quyền `Xem / Thêm / Sửa / Xóa` từng phân hệ), và **Nhật ký kiểm toán JSON trước/sau (`audit_logs`)**. |
| **Trải nghiệm Desktop hiện đại** | Giao diện FlatLaf + `MigLayout` thẻ trắng thoáng mắt, **37 icon Vector SVG sắc nét chuẩn HiDPI**, **Phân trang trên toàn bộ các phân hệ** (`10/15/20/50` dòng/trang), xử lý bất đồng bộ không đơ UI (`AsyncTask` / `SwingWorker`), đồng bộ thời gian thực qua `AppEventBus`, nháy đúp chuột để sửa nhanh. |
| **DevOps, CI/CD & Đóng gói `.exe`** | Khởi chạy DB chỉ với 1 lệnh Docker Compose (`mysql:8.4` + `adminer:4`), Flyway tự động migrate 4 phiên bản, Maven Wrapper (`mvnw`), GitHub Actions CI chạy tự động **55 bài test JUnit 5 + Mockito + Testcontainers**, và script JDK 21 `jpackage` xuất file `LoopyShoePOS.exe` chạy độc lập. |

---

## Kiến trúc hệ thống

```mermaid
flowchart TB
    subgraph UI["Tầng Giao diện (Java Swing + FlatLaf 3.5 + 37 Vector SVG)"]
        Login["LoginFrame"]
        Shell["MainFrame (Sidebar trắng theo RBAC động)"]
        Panels["12 Phân hệ: Trang chủ, POS, Ca thu ngân, Sản phẩm, Hóa đơn, Phiếu nhập, NCC, Khuyến mãi, Khách hàng, Nhân viên, Phân quyền, Kiểm toán"]
        Async["AsyncTask (SwingWorker) & AppEventBus"]
        Login --> Shell --> Panels
        Panels <--> Async
    end

    subgraph SVC["Tầng Nghiệp vụ & Báo cáo (Manual DI qua AppContext)"]
        Auth["AuthService (BCrypt + Khóa Brute-Force + Nạp Nhóm quyền)"]
        Core["OrderService • PurchaseOrderService • ShiftService • PromotionService"]
        Master["CatalogService • CustomerService • SupplierService • StaffService • PermissionService • AuditService"]
        Reports["ReportService • PdfReportService • BarcodeLabelService • VietQrGenerator • ExcelService"]
        Tx["TransactionManager (ThreadLocal&lt;Connection&gt;)"]
        Session["SessionContext (Kiểm soát quyền Xem/Thêm/Sửa/Xóa)"]
    end

    subgraph REPO["Tầng Truy xuất dữ liệu (Pure JDBC)"]
        Helper["JdbcHelper + RowMapper (PreparedStatement)"]
        Repos["16 Repository (FOR UPDATE OF v • WITH RECURSIVE CTE)"]
    end

    subgraph INFRA["Hạ tầng"]
        Hikari["HikariCP Connection Pool"]
        Flyway["Flyway Migrator (V1 → V4)"]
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

## Thiết kế Cơ sở dữ liệu (20 bảng chuẩn hóa)

Quản lý tự động hoàn toàn bằng Flyway:
- [`V1__init_schema.sql`](src/main/resources/db/migration/V1__init_schema.sql) — Khởi tạo 17 bảng nghiệp vụ cốt lõi (khóa ngoại, index, check constraint).
- [`V2__seed_demo_data.sql`](src/main/resources/db/migration/V2__seed_demo_data.sql) — Khởi tạo dữ liệu demo tối thiểu & 3 tài khoản mẫu (BCrypt).
- [`V3__dynamic_rbac_permissions.sql`](src/main/resources/db/migration/V3__dynamic_rbac_permissions.sql) — Bảng phân quyền chi tiết `role_permissions`.
- [`V4__custom_permission_groups.sql`](src/main/resources/db/migration/V4__custom_permission_groups.sql) — Nhóm quyền tùy chỉnh động (`permission_groups`, `permission_group_items`, `accounts.permission_group_id`).

```mermaid
erDiagram
    brands ||--o{ products : "phân loại hãng"
    categories ||--o{ products : "nhóm giày"
    products ||--o{ product_variants : "biến thể Size x Màu"
    products ||--o{ promotion_products : "áp dụng KM"
    promotions ||--o{ promotion_products : "bao gồm"

    permission_groups ||--o{ permission_group_items : "ma trận CRUD"
    permission_groups ||--o{ accounts : "gán quyền cho"
    employees ||--|| accounts : "sở hữu"
    accounts ||--o{ audit_logs : "ghi nhật ký"
    employees ||--o{ cash_shifts : "mở/chốt ca"
    employees ||--o{ orders : "lập hóa đơn"
    employees ||--o{ purchase_orders : "lập phiếu nhập"
    employees ||--o{ stock_movements : "thực hiện"

    customers ||--o{ orders : "mua hàng"
    cash_shifts ||--o{ orders : "thuộc ca"
    promotions ||--o{ orders : "áp mã voucher"
    orders ||--o{ order_items : "chi tiết đơn"
    product_variants ||--o{ order_items : "SKU đã bán"

    suppliers ||--o{ purchase_orders : "cung cấp"
    purchase_orders ||--o{ purchase_order_items : "chi tiết nhập"
    product_variants ||--o{ purchase_order_items : "SKU nhập kho"
    product_variants ||--o{ stock_movements : "thẻ kho lịch sử"
```

---

## Hướng dẫn cài đặt & chạy nhanh (2 bước)

### Yêu cầu môi trường
- **Docker Desktop** (chạy MySQL 8.4 + Adminer)
- **JDK 21** (dự án đã tích hợp sẵn Maven Wrapper `mvnw` / `mvnw.cmd`, không cần cài Maven toàn cục)

### Bước 1: Khởi động MySQL 8.4 & Adminer qua Docker Compose
```powershell
copy .env.example .env
docker compose up -d
```
- **MySQL 8.4** chạy ở cổng `localhost:3307` (tránh xung đột với MySQL/XAMPP cổng `3306` trên máy).
- **Adminer (Giao diện web quản lý DB)** truy cập tại `http://localhost:8081` (Server: `mysql`, DB: `loopy_shoe_store`, User: `loopy_user`).

### Bước 2: Build, Kiểm thử & Khởi chạy ứng dụng
```powershell
# Chạy toàn bộ 55 test (Unit + Testcontainers MySQL 8.4) và đóng gói Fat JAR
.\mvnw.cmd package

# Mở ứng dụng Desktop POS (Flyway tự động chạy migration V1 → V4 ở lần đầu)
java -jar target\loopy-shoe-pos.jar
```

> **Tùy chọn — Nạp bộ dữ liệu mẫu phong phú (≥ 30 dòng cho mỗi bảng)**:
> ```powershell
> .\scripts\apply-rich-seed.ps1
> # Áp dụng file sample-data/seed-rich-demo-data.sql (chạy lại nhiều lần an toàn, có sẵn dữ liệu doanh thu nhiều ngày để biểu đồ Dashboard hiển thị sinh động)
> ```

> **Kiểm tra nhanh kết nối DB & Migration qua dòng lệnh (không mở GUI)**:
> ```powershell
> java -jar target\loopy-shoe-pos.jar --verify-only
> ```

### Tùy chọn: Đóng gói thành file `.exe` chạy độc lập trên Windows (`jpackage`)
```powershell
.\scripts\build-exe.ps1
# Kết quả: target\dist\LoopyShoePOS\LoopyShoePOS.exe (tích hợp sẵn runtime JRE)
```

---

## Tài khoản Demo & Hệ thống Nhóm quyền (RBAC)

Các tài khoản mẫu được khởi tạo tự động qua Flyway (mật khẩu đã băm bằng `BCrypt`):

| Tên đăng nhập | Mật khẩu | Nhóm quyền mặc định | Phạm vi truy cập mặc định |
| :--- | :--- | :--- | :--- |
| `admin` | `admin123` | **Quản trị viên (`ADMIN`)** | Toàn quyền 12 phân hệ, quản trị Nhân viên, tạo/sửa/xóa Nhóm quyền tùy chỉnh & xem Nhật ký kiểm toán |
| `sales` | `sales123` | **Nhân viên bán hàng (`SALES_STAFF`)** | Trang chủ, Bán hàng POS, Ca thu ngân, xem Sản phẩm, Hóa đơn & Đổi size, xem Khuyến mãi, Khách hàng |
| `warehouse` | `warehouse123` | **Nhân viên kho (`WAREHOUSE_STAFF`)** | Trang chủ, Sản phẩm/Ảnh/Ma trận SKU/Excel, xem Hóa đơn, Phiếu nhập & Thẻ kho, Nhà cung cấp |

> Ngoài 3 nhóm hệ thống được bảo vệ trên, hệ thống còn tạo sẵn 2 nhóm tùy chỉnh mẫu (**Cửa hàng trưởng** và **Kế toán / Kiểm soát**) và cho phép Quản trị viên **tạo thêm không giới hạn nhóm quyền mới** trong phân hệ **Phân quyền**.

---

## Phím tắt POS & Thao tác nhanh

| Phím tắt / Thao tác | Chức năng |
| :--- | :--- |
| `F2` | Focus nhanh ô quét mã vạch / nhập mã SKU trên màn hình POS |
| `F4` | Treo giỏ hàng hiện tại (`Treo đơn`) để phục vụ khách tiếp theo |
| `F6` | Khôi phục giỏ hàng đang treo (`Mở đơn treo`) |
| `F9` | Thanh toán, sinh hóa đơn / mã VietQR (`Thanh toán`) |
| `ESC` | Làm mới giỏ hàng POS (hoặc đóng nhanh hộp thoại đang mở) |
| **Nháy đúp chuột (Double-click)** | Thêm nhanh giày vào giỏ (POS); Mở hộp thoại Sửa nhanh (Sản phẩm, Phiếu nhập nháp, Khuyến mãi, Khách hàng, Nhà cung cấp, Nhân viên, Tài khoản, Nhóm quyền); Đổi size (Chi tiết hóa đơn); Xem chi tiết (Ca thu ngân, Nhật ký kiểm toán) |

---

## Bộ kiểm thử tự động (55 Test Cases)

Chạy toàn bộ kiểm thử bất cứ lúc nào (yêu cầu Docker đang chạy cho Testcontainers MySQL 8.4):
```powershell
.\mvnw.cmd test
```

| Bộ kiểm thử | Phạm vi xác minh |
| :--- | :--- |
| `DatabaseMigrationTest` *(Testcontainers)* | Xác minh Flyway `V1 → V4` trên MySQL 8.4 sạch, kiểm tra đủ 20 bảng, BCrypt seed, rollback và `CHECK (stock_quantity >= 0)` |
| `Phase1MasterDataTest` *(Testcontainers)* | Luồng đầy đủ Thương hiệu, Loại giày, Mẫu giày, Sinh ma trận SKU, Khóa tài khoản Brute-Force, Nhân viên, Khách hàng, Nhà cung cấp |
| `Phase2TransactionsTest` *(Testcontainers)* | Rollback ACID khi lỗi giữa chừng, **Stress Test 5 luồng đồng thời mua 2 đôi cuối cùng** (đúng 2 thành công, 3 báo hết hàng, tồn cuối = `0`), Đổi size giày, Nhập kho bình quân gia quyền, Đối soát ca thu ngân |
| `Phase3ReportsAndExportsTest` *(Testcontainers)* | Tính chuẩn lợi nhuận gộp bằng CTE, xuất PDF đen trắng (Hóa đơn / Phiếu nhập / Chốt ca), Tem mã vạch Code128, Xuất & Nhập Excel có kiểm tra từng dòng |
| `DynamicRbacAndCrudTest` *(Testcontainers)* | Phân quyền động `Xem / Thêm / Sửa / Xóa`, vòng đời đầy đủ nhóm quyền tùy chỉnh (tạo → gán tài khoản → đăng nhập kiểm tra quyền → chặn xóa khi còn tài khoản → chuyển nhóm → xóa), cơ chế Xóa thông minh |
| `AuthServiceTest`, `CatalogServiceTest`, `CustomerServiceTest`, `PromotionServiceTest`, `ShiftServiceTest`, `StaffServiceTest` | Unit test quy tắc nghiệp vụ & phân quyền bằng JUnit 5 + Mockito |
| `TransactionManagerTest`, `AppConfigTest`, `VietQrGeneratorTest`, `UiSvgIconTest`, `PaginationBarTest`, `ProductImageStorageTest` | Kiểm thử ngữ nghĩa `ThreadLocal` transaction, chuẩn payload EMVCo CRC16-CCITT VietQR, render 37 icon SVG ở chế độ headless, phân trang và lưu/thumbnail ảnh sản phẩm |

---

## Cấu trúc dự án

```text
├── .github/workflows/ci.yml        # GitHub Actions CI (Java 21 + Testcontainers MySQL 8.4)
├── docker-compose.yml              # Docker MySQL 8.4 (cổng 3307) + Adminer (cổng 8081)
├── docs/screenshots/               # Bộ 8 ảnh chụp giao diện thực tế
├── pom.xml                         # Cấu hình Maven 21 + Shade Fat JAR
├── sample-data/                    # File SQL seed dữ liệu demo phong phú (≥ 30 dòng/bảng)
├── scripts/                        # apply-rich-seed.ps1 & build-exe.ps1 (jpackage .exe)
└── src/
    ├── main/
    │   ├── java/com/loopy/shoestore/
    │   │   ├── Main.java           # Điểm khởi chạy (--verify-only CLI & FlatLaf GUI)
    │   │   ├── common/             # Exception chuẩn hóa, PageResult, ValidationUtils
    │   │   ├── config/             # AppConfig (.env), AppContext (Manual DI), SessionContext
    │   │   ├── db/                 # DatabaseManager (HikariCP), TransactionManager, FlywayMigrator
    │   │   ├── domain/             # Java 21 immutable records & enums
    │   │   ├── event/              # AppEventBus đồng bộ dữ liệu giữa các màn hình
    │   │   ├── repository/         # 16 Pure JDBC repositories + JdbcHelper
    │   │   ├── service/            # 12 Service nghiệp vụ quản lý Transaction & RBAC
    │   │   ├── report/             # OpenPDF đen trắng, Code128, VietQR, Apache POI Excel
    │   │   └── ui/                 # 12 màn hình FlatLaf, StyledDialog, PaginationBar, ProductImageStorage
    │   └── resources/
    │       ├── db/migration/       # V1 → V4 Flyway SQL migrations
    │       ├── fonts/              # Font TTF tiếng Việt nhúng vào PDF
    │       ├── product-images/     # 9 ảnh minh họa giày vector mặc định
    │       └── svg/                # 37 icon vector SVG chuẩn HiDPI
    └── test/java/com/loopy/shoestore/
        └── ...                     # 17 lớp test (55 bài kiểm thử Unit & Testcontainers)
```

---

## So sánh trước và sau nâng cấp (`legacy-swing` vs `main`)

| Tiêu chí | Đồ án năm 2 (`legacy-swing`) | Phiên bản MVP v2 (`main`) |
| :--- | :--- | :--- |
| **Build & Thư viện** | Eclipse project + commit >30 file `.jar` thủ công | Maven + Wrapper + Shade Fat JAR + đóng gói `jpackage` `.exe` |
| **Cài đặt CSDL** | Cài XAMPP/MySQL thủ công + import tay file SQL | 1 lệnh `docker compose up -d` (MySQL 8.4) + Flyway tự migrate V1→V4 |
| **SQL & Bảo mật** | Nối chuỗi SQL dễ dính SQLi, lưu mật khẩu văn bản thuần | 100% `PreparedStatement`, HikariCP, `jBCrypt`, khóa Brute-Force, Audit Log JSON |
| **Transaction & Đồng thời** | Auto-commit từng câu lẻ, có thể bán âm kho | Custom `ThreadLocal` ACID `TransactionManager` + khóa dòng `FOR UPDATE OF v` |
| **Quản lý Giày & Ảnh** | Bảng phẳng gộp mẫu/size, chưa quản lý ảnh | Chuẩn hóa `products` → `product_variants` (Size × Màu) + ảnh sản phẩm + thẻ kho |
| **Phân quyền (RBAC)** | Fix cứng theo vài vai trò trong code giao diện | Nhóm quyền tùy chỉnh không giới hạn (`Xem / Thêm / Sửa / Xóa`) kiểm soát từ tầng Service |
| **Báo cáo & In ấn** | Số liệu thống kê cứng, truy vấn join sai lệch | Biểu đồ Lợi nhuận gộp dùng CTE chuẩn xác, PDF đen trắng chuẩn in, VietQR, tem mã vạch, Excel |
| **Giao diện & UX** | Tọa độ cứng `null` layout, ảnh PNG vỡ hình, không phân trang | FlatLaf + `MigLayout`, 37 Vector SVG, phân trang toàn app, `SwingWorker` mượt mà |
| **Kiểm thử & CI** | 0 bài test tự động | **55 bài kiểm thử tự động** (JUnit 5 + Mockito + Testcontainers MySQL 8.4) + GitHub Actions CI |
