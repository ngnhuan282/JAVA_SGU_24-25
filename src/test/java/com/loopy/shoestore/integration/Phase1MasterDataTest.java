package com.loopy.shoestore.integration;

import com.loopy.shoestore.common.AuthenticationException;
import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.config.AppConfig;
import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.domain.Account;
import com.loopy.shoestore.domain.AuditLog;
import com.loopy.shoestore.domain.Brand;
import com.loopy.shoestore.domain.BulkVariantGenerationResult;
import com.loopy.shoestore.domain.Category;
import com.loopy.shoestore.domain.Customer;
import com.loopy.shoestore.domain.Employee;
import com.loopy.shoestore.domain.Product;
import com.loopy.shoestore.domain.ProductVariant;
import com.loopy.shoestore.domain.Role;
import com.loopy.shoestore.domain.Supplier;
import com.loopy.shoestore.domain.VariantFilter;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers(disabledWithoutDocker = true)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class Phase1MasterDataTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("loopy_phase1_test")
            .withUsername("test_user")
            .withPassword("test_pass")
            .withCommand("--character-set-server=utf8mb4", "--collation-server=utf8mb4_unicode_ci");

    private static AppContext ctx;

    @BeforeAll
    static void setUp() {
        AppConfig config = AppConfig.forDatabase(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        ctx = new AppContext(config);
    }

    @AfterAll
    static void tearDown() {
        if (ctx != null) {
            ctx.close();
        }
    }

    @Test
    @Order(1)
    void bruteForceLockoutAndAdminUnlockFlow() {
        // 5 consecutive wrong logins lock 'sales' account
        for (int i = 0; i < 5; i++) {
            assertThrows(AuthenticationException.class, () -> ctx.getAuthService().login("sales", "bad-pass"));
        }

        // Even right password is now rejected while locked
        AuthenticationException lockedEx = assertThrows(AuthenticationException.class,
                () -> ctx.getAuthService().login("sales", "sales123"));
        assertTrue(lockedEx.getMessage().contains("tạm khóa"));

        // Admin signs in and unlocks sales account
        ctx.getAuthService().login("admin", "admin123");
        Account salesAcc = ctx.getAccountRepository().findByUsername("sales").orElseThrow();
        ctx.getStaffService().unlockAccount(salesAcc.id());

        // Sales can now sign in cleanly
        ctx.getAuthService().logout();
        assertEquals("sales", ctx.getAuthService().login("sales", "sales123").username());
        ctx.getAuthService().logout();
    }

    @Test
    @Order(2)
    void catalogBulkVariantGenerationAndMultiFilterSearch() {
        ctx.getAuthService().login("admin", "admin123");

        Brand puma = ctx.getCatalogService().createBrand("Puma");
        Category running = ctx.getCatalogService().createCategory("Chạy bộ chuyên dụng");
        Product model = ctx.getCatalogService().createProduct(
                null, "Puma Velocity Nitro", puma.id(), running.id(),
                "Vải lưới Nitro", "Running", "Giày chạy bộ nhẹ", null
        );
        assertEquals("SP008", model.code());

        // Generate 2 colors x 3 sizes = 6 variants
        BulkVariantGenerationResult firstRun = ctx.getCatalogService().generateVariantsBulk(
                model.id(),
                List.of("Đen", "Xanh Navy"),
                List.of(40, 41, 42),
                new BigDecimal("1400000"),
                new BigDecimal("2300000"),
                4
        );
        assertEquals(6, firstRun.createdCount());
        assertEquals(0, firstRun.skippedDuplicates());

        // Re-run with overlap (41, 42 already exist; 43 is new -> 4 skipped, 2 created)
        BulkVariantGenerationResult secondRun = ctx.getCatalogService().generateVariantsBulk(
                model.id(),
                List.of("Đen", "Xanh Navy"),
                List.of(41, 42, 43),
                new BigDecimal("1400000"),
                new BigDecimal("2300000"),
                4
        );
        assertEquals(2, secondRun.createdCount());
        assertEquals(4, secondRun.skippedDuplicates());

        // Multi-criteria paginated search
        VariantFilter filter = new VariantFilter(
                "Velocity", null, puma.id(), running.id(), "Xanh Navy", 43,
                new BigDecimal("2000000"), new BigDecimal("2500000"), false, false, true
        );
        PageResult<ProductVariant> page = ctx.getCatalogService().searchVariants(filter, 0, 10);
        assertEquals(1, page.totalElements());
        assertEquals(43, page.items().get(0).size());

        // Low-stock query returns seeded low-stock items
        assertFalse(ctx.getCatalogService().listLowStockVariants().isEmpty());
    }

    @Test
    @Order(3)
    void customerSupplierStaffAndAuditLogsPersistEndToEnd() {
        ctx.getAuthService().login("admin", "admin123");

        Customer customer = ctx.getCustomerService().createCustomer(null, "Đỗ Minh Khôi", "0988777666", "Q.3, TP.HCM");
        assertEquals("KH005", customer.code());

        Supplier supplier = ctx.getSupplierService().createSupplier(null, "Puma Vietnam Distributor", "0988111222", "Q.7, TP.HCM");
        assertEquals("NCC06", supplier.code());

        Employee employee = ctx.getStaffService().createEmployee(null, "Bùi Gia Huy", "0977666555", "huy@loopyshoes.vn", new BigDecimal("11500000"));
        assertEquals("NV006", employee.code());

        Account account = ctx.getStaffService().createAccount(employee.id(), "huy.sales", "secret123", Role.SALES_STAFF);
        assertEquals("huy.sales", account.username());

        // Verify audit logs captured our actions
        PageResult<AuditLog> logs = ctx.getAuditService().searchLogs(null, "ACCOUNT_LOCKED", "ACCOUNT", null, null, 0, 10);
        assertTrue(logs.totalElements() >= 1);
    }
}
