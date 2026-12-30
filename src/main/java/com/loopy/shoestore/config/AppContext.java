package com.loopy.shoestore.config;

import com.loopy.shoestore.db.DatabaseManager;
import com.loopy.shoestore.db.FlywayMigrator;
import com.loopy.shoestore.db.TransactionManager;
import com.loopy.shoestore.event.AppEventBus;
import com.loopy.shoestore.report.BarcodeLabelService;
import com.loopy.shoestore.report.ExcelService;
import com.loopy.shoestore.report.PdfReportService;
import com.loopy.shoestore.report.VietQrGenerator;
import com.loopy.shoestore.repository.AccountRepository;
import com.loopy.shoestore.repository.AuditLogRepository;
import com.loopy.shoestore.repository.BrandRepository;
import com.loopy.shoestore.repository.CashShiftRepository;
import com.loopy.shoestore.repository.CategoryRepository;
import com.loopy.shoestore.repository.CustomerRepository;
import com.loopy.shoestore.repository.EmployeeRepository;
import com.loopy.shoestore.repository.JdbcHelper;
import com.loopy.shoestore.repository.OrderRepository;
import com.loopy.shoestore.repository.PermissionGroupRepository;
import com.loopy.shoestore.repository.ProductRepository;
import com.loopy.shoestore.repository.ProductVariantRepository;
import com.loopy.shoestore.repository.PromotionRepository;
import com.loopy.shoestore.repository.PurchaseOrderRepository;
import com.loopy.shoestore.repository.ReportRepository;
import com.loopy.shoestore.repository.RolePermissionRepository;
import com.loopy.shoestore.repository.StockMovementRepository;
import com.loopy.shoestore.repository.SupplierRepository;
import com.loopy.shoestore.service.AuditService;
import com.loopy.shoestore.service.AuthService;
import com.loopy.shoestore.service.CatalogService;
import com.loopy.shoestore.service.CustomerService;
import com.loopy.shoestore.service.OrderService;
import com.loopy.shoestore.service.PermissionService;
import com.loopy.shoestore.service.PromotionService;
import com.loopy.shoestore.service.PurchaseOrderService;
import com.loopy.shoestore.service.ReportService;
import com.loopy.shoestore.service.ShiftService;
import com.loopy.shoestore.service.StaffService;
import com.loopy.shoestore.service.SupplierService;
import org.flywaydb.core.api.output.MigrateResult;

/**
 * Manual Dependency Injection Composition Root.
 * Wires infrastructure, repositories, services, reporting exporters, and event bus cleanly without a framework.
 */
public final class AppContext implements AutoCloseable {

    private final AppConfig config;
    private final DatabaseManager databaseManager;
    private final TransactionManager transactionManager;
    private final JdbcHelper jdbcHelper;
    private final SessionContext sessionContext;
    private final AppEventBus eventBus;
    private final String schemaVersion;

    // Repositories
    private final BrandRepository brandRepository;
    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final ProductVariantRepository productVariantRepository;
    private final EmployeeRepository employeeRepository;
    private final AccountRepository accountRepository;
    private final AuditLogRepository auditLogRepository;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;
    private final PromotionRepository promotionRepository;
    private final CashShiftRepository cashShiftRepository;
    private final OrderRepository orderRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final StockMovementRepository stockMovementRepository;
    private final ReportRepository reportRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final PermissionGroupRepository permissionGroupRepository;

    // Services
    private final AuditService auditService;
    private final AuthService authService;
    private final PermissionService permissionService;
    private final CatalogService catalogService;
    private final StaffService staffService;
    private final CustomerService customerService;
    private final SupplierService supplierService;
    private final PromotionService promotionService;
    private final ShiftService shiftService;
    private final OrderService orderService;
    private final PurchaseOrderService purchaseOrderService;
    private final ReportService reportService;

    // Reporting & Export
    private final VietQrGenerator vietQrGenerator;
    private final BarcodeLabelService barcodeLabelService;
    private final PdfReportService pdfReportService;
    private final ExcelService excelService;

    public AppContext(AppConfig config) {
        this.config = config;
        this.databaseManager = new DatabaseManager(config);
        if (!this.databaseManager.isHealthy()) {
            this.databaseManager.close();
            throw new IllegalStateException(
                    "Không thể kết nối cơ sở dữ liệu MySQL. Hãy chạy 'docker compose up -d' trước khi mở ứng dụng."
            );
        }

        MigrateResult migration = new FlywayMigrator(databaseManager.getDataSource()).migrate();
        this.schemaVersion = FlywayMigrator.resolveVersion(migration);

        this.transactionManager = new TransactionManager(databaseManager.getDataSource());
        this.jdbcHelper = new JdbcHelper(transactionManager);
        this.sessionContext = new SessionContext();
        this.eventBus = new AppEventBus();

        // Repositories
        this.brandRepository = new BrandRepository(jdbcHelper);
        this.categoryRepository = new CategoryRepository(jdbcHelper);
        this.productRepository = new ProductRepository(jdbcHelper);
        this.productVariantRepository = new ProductVariantRepository(jdbcHelper);
        this.employeeRepository = new EmployeeRepository(jdbcHelper);
        this.accountRepository = new AccountRepository(jdbcHelper);
        this.auditLogRepository = new AuditLogRepository(jdbcHelper);
        this.customerRepository = new CustomerRepository(jdbcHelper);
        this.supplierRepository = new SupplierRepository(jdbcHelper);
        this.promotionRepository = new PromotionRepository(jdbcHelper);
        this.cashShiftRepository = new CashShiftRepository(jdbcHelper);
        this.orderRepository = new OrderRepository(jdbcHelper);
        this.purchaseOrderRepository = new PurchaseOrderRepository(jdbcHelper);
        this.stockMovementRepository = new StockMovementRepository(jdbcHelper);
        this.reportRepository = new ReportRepository(jdbcHelper);
        this.rolePermissionRepository = new RolePermissionRepository(jdbcHelper);
        this.permissionGroupRepository = new PermissionGroupRepository(jdbcHelper);

        // Services
        this.auditService = new AuditService(auditLogRepository, sessionContext);
        this.authService = new AuthService(
                accountRepository, rolePermissionRepository, permissionGroupRepository,
                sessionContext, auditService, transactionManager, java.time.Clock.systemDefaultZone()
        );
        this.permissionService = new PermissionService(
                rolePermissionRepository, permissionGroupRepository,
                transactionManager, sessionContext, auditService, eventBus
        );
        this.catalogService = new CatalogService(
                brandRepository, categoryRepository, productRepository, productVariantRepository,
                transactionManager, sessionContext, auditService, eventBus
        );
        this.staffService = new StaffService(
                employeeRepository, accountRepository, permissionGroupRepository,
                transactionManager, sessionContext, auditService, eventBus
        );
        this.customerService = new CustomerService(
                customerRepository, transactionManager, sessionContext, auditService, eventBus
        );
        this.supplierService = new SupplierService(
                supplierRepository, transactionManager, sessionContext, auditService
        );
        this.promotionService = new PromotionService(
                promotionRepository, transactionManager, sessionContext, auditService
        );
        this.shiftService = new ShiftService(
                cashShiftRepository, transactionManager, sessionContext, auditService, eventBus
        );
        this.orderService = new OrderService(
                orderRepository, productVariantRepository, customerRepository, cashShiftRepository,
                promotionRepository, stockMovementRepository, promotionService,
                transactionManager, sessionContext, auditService, eventBus
        );
        this.purchaseOrderService = new PurchaseOrderService(
                purchaseOrderRepository, supplierRepository, productVariantRepository, stockMovementRepository,
                transactionManager, sessionContext, auditService, eventBus
        );
        this.reportService = new ReportService(reportRepository, sessionContext);

        // Reporting & Export
        this.vietQrGenerator = new VietQrGenerator(config);
        this.barcodeLabelService = new BarcodeLabelService();
        this.pdfReportService = new PdfReportService(vietQrGenerator);
        this.excelService = new ExcelService();
    }

    public AppConfig getConfig() { return config; }
    public DatabaseManager getDatabaseManager() { return databaseManager; }
    public TransactionManager getTransactionManager() { return transactionManager; }
    public JdbcHelper getJdbcHelper() { return jdbcHelper; }
    public SessionContext getSessionContext() { return sessionContext; }
    public AppEventBus getEventBus() { return eventBus; }
    public String getSchemaVersion() { return schemaVersion; }

    public BrandRepository getBrandRepository() { return brandRepository; }
    public CategoryRepository getCategoryRepository() { return categoryRepository; }
    public ProductRepository getProductRepository() { return productRepository; }
    public ProductVariantRepository getProductVariantRepository() { return productVariantRepository; }
    public EmployeeRepository getEmployeeRepository() { return employeeRepository; }
    public AccountRepository getAccountRepository() { return accountRepository; }
    public AuditLogRepository getAuditLogRepository() { return auditLogRepository; }
    public CustomerRepository getCustomerRepository() { return customerRepository; }
    public SupplierRepository getSupplierRepository() { return supplierRepository; }
    public PromotionRepository getPromotionRepository() { return promotionRepository; }
    public CashShiftRepository getCashShiftRepository() { return cashShiftRepository; }
    public OrderRepository getOrderRepository() { return orderRepository; }
    public PurchaseOrderRepository getPurchaseOrderRepository() { return purchaseOrderRepository; }
    public StockMovementRepository getStockMovementRepository() { return stockMovementRepository; }
    public ReportRepository getReportRepository() { return reportRepository; }
    public RolePermissionRepository getRolePermissionRepository() { return rolePermissionRepository; }
    public PermissionGroupRepository getPermissionGroupRepository() { return permissionGroupRepository; }

    public AuditService getAuditService() { return auditService; }
    public AuthService getAuthService() { return authService; }
    public PermissionService getPermissionService() { return permissionService; }
    public CatalogService getCatalogService() { return catalogService; }
    public StaffService getStaffService() { return staffService; }
    public CustomerService getCustomerService() { return customerService; }
    public SupplierService getSupplierService() { return supplierService; }
    public PromotionService getPromotionService() { return promotionService; }
    public ShiftService getShiftService() { return shiftService; }
    public OrderService getOrderService() { return orderService; }
    public PurchaseOrderService getPurchaseOrderService() { return purchaseOrderService; }
    public ReportService getReportService() { return reportService; }

    public VietQrGenerator getVietQrGenerator() { return vietQrGenerator; }
    public BarcodeLabelService getBarcodeLabelService() { return barcodeLabelService; }
    public PdfReportService getPdfReportService() { return pdfReportService; }
    public ExcelService getExcelService() { return excelService; }

    @Override
    public void close() {
        sessionContext.clear();
        databaseManager.close();
    }
}
