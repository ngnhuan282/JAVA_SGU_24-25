package com.loopy.shoestore.integration;

import com.loopy.shoestore.common.AuthorizationException;
import com.loopy.shoestore.common.BusinessException;
import com.loopy.shoestore.config.AppConfig;
import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.domain.Account;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.AuthenticatedUser;
import com.loopy.shoestore.domain.Customer;
import com.loopy.shoestore.domain.DiscountType;
import com.loopy.shoestore.domain.Employee;
import com.loopy.shoestore.domain.GroupPermission;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.domain.PermissionGroup;
import com.loopy.shoestore.domain.Promotion;
import com.loopy.shoestore.domain.PromotionScope;
import com.loopy.shoestore.domain.Role;
import com.loopy.shoestore.domain.RolePermission;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end verification of dynamic database-backed RBAC (VIEW/CREATE/UPDATE/DELETE)
 * and safe hard-delete vs soft-deactivate CRUD behavior.
 */
@Testcontainers(disabledWithoutDocker = true)
class DynamicRbacAndCrudTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("loopy_rbac_test")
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
    void dynamicPermissions_grantAndRevokeForSalesStaff_takeEffectImmediatelyInDatabaseAndServices() {
        // 1. By default, SALES_STAFF cannot create a promotion
        ctx.getAuthService().login("sales", "sales123");
        assertFalse(ctx.getSessionContext().hasPermission(AppModule.PROMOTION, PermissionAction.CREATE));
        assertThrows(AuthorizationException.class, () ->
                ctx.getPromotionService().createPromotion(
                        "SALES-TEST", "Test", PromotionScope.ORDER, DiscountType.FIXED_AMOUNT,
                        new BigDecimal("20000"), BigDecimal.ZERO, null, null,
                        LocalDateTime.now(), LocalDateTime.now().plusDays(10), List.of()
                )
        );
        ctx.getAuthService().logout();

        // 2. ADMIN grants PROMOTION (VIEW/CREATE/UPDATE/DELETE) and revokes CUSTOMER CREATE from SALES_STAFF
        ctx.getAuthService().login("admin", "admin123");
        List<RolePermission> salesMatrix = new ArrayList<>(ctx.getPermissionService().getPermissionsForRole(Role.SALES_STAFF));
        List<RolePermission> updated = new ArrayList<>();
        for (RolePermission rp : salesMatrix) {
            if (rp.module() == AppModule.PROMOTION) {
                updated.add(new RolePermission(rp.id(), Role.SALES_STAFF, AppModule.PROMOTION, true, true, true, true));
            } else if (rp.module() == AppModule.CUSTOMER) {
                updated.add(new RolePermission(rp.id(), Role.SALES_STAFF, AppModule.CUSTOMER, true, false, true, false));
            } else {
                updated.add(rp);
            }
        }
        ctx.getPermissionService().updateRolePermissions(Role.SALES_STAFF, updated);
        ctx.getAuthService().logout();

        // 3. SALES_STAFF signs back in -> can now create & delete a promotion, but CANNOT create a customer
        ctx.getAuthService().login("sales", "sales123");
        assertTrue(ctx.getSessionContext().hasPermission(AppModule.PROMOTION, PermissionAction.CREATE));
        assertTrue(ctx.getSessionContext().hasPermission(AppModule.PROMOTION, PermissionAction.DELETE));
        assertFalse(ctx.getSessionContext().hasPermission(AppModule.CUSTOMER, PermissionAction.CREATE));

        Promotion created = ctx.getPromotionService().createPromotion(
                "SALES-OK", "Sales Created Promo", PromotionScope.ORDER, DiscountType.FIXED_AMOUNT,
                new BigDecimal("25000"), BigDecimal.ZERO, null, null,
                LocalDateTime.now(), LocalDateTime.now().plusDays(10), List.of()
        );
        // Unused promotion -> hard delete returns true
        assertTrue(ctx.getPromotionService().deletePromotion(created.id()));

        // Customer CREATE was revoked -> throws AuthorizationException
        assertThrows(AuthorizationException.class, () ->
                ctx.getCustomerService().createCustomer(null, "Nguyễn Văn Bị Chặn", "0901999888", "Q.1")
        );
        ctx.getAuthService().logout();

        // Restore SALES_STAFF defaults so shared container stays clean
        ctx.getAuthService().login("admin", "admin123");
        ctx.getPermissionService().resetRoleToDefaults(Role.SALES_STAFF);
        ctx.getAuthService().logout();
    }

    @Test
    void smartDelete_hardDeletesUnusedRecordsAndSoftDeactivatesReferencedRecords() {
        ctx.getAuthService().login("admin", "admin123");

        // Unused customer -> hard-deleted
        Customer fresh = ctx.getCustomerService().createCustomer(null, "Trần Xóa Cứng", "0902888777", "Q.5");
        assertTrue(ctx.getCustomerService().deleteCustomer(fresh.id()));
        assertTrue(ctx.getCustomerRepository().findById(fresh.id()).isEmpty());

        // Customer #1 is referenced by seeded order #1 -> soft-deactivated (is_active = false)
        assertFalse(ctx.getCustomerService().deleteCustomer(1L));
        Customer softDeleted = ctx.getCustomerRepository().findById(1L).orElseThrow();
        assertFalse(softDeleted.active());

        // Admin cannot self-lockout PERMISSION module even if attempting to uncheck all
        List<RolePermission> adminAttempt = List.of(
                new RolePermission(0L, Role.ADMIN, AppModule.PERMISSION, false, false, false, false)
        );
        ctx.getPermissionService().updateRolePermissions(Role.ADMIN, adminAttempt);
        assertTrue(ctx.getSessionContext().hasPermission(AppModule.PERMISSION, PermissionAction.VIEW));
        assertTrue(ctx.getSessionContext().hasPermission(AppModule.PERMISSION, PermissionAction.UPDATE));
        // Restore ADMIN defaults so subsequent tests keep full PERMISSION CRUD
        ctx.getPermissionService().resetRoleToDefaults(Role.ADMIN);
        ctx.getAuthService().logout();
    }

    @Test
    void customPermissionGroup_fullLifecycle_createAssignEnforceAndSafeDelete() {
        ctx.getAuthService().login("admin", "admin123");

        // 1. Seeded groups include 3 system + 2 custom (STORE_MANAGER, ACCOUNTANT)
        List<PermissionGroup> initialGroups = ctx.getPermissionService().listGroups(null, false);
        assertTrue(initialGroups.size() >= 5);
        PermissionGroup adminGroup = initialGroups.stream()
                .filter(g -> "ADMIN".equals(g.code())).findFirst().orElseThrow();
        assertTrue(adminGroup.systemGroup());
        assertThrows(BusinessException.class, () -> ctx.getPermissionService().deleteGroup(adminGroup.id()));

        // 2. Create a brand-new custom group with blank code (auto-generated NQ001)
        PermissionGroup mktGroup = ctx.getPermissionService().createGroup(
                null,
                "Thực tập sinh Marketing",
                "Quản lý chương trình khuyến mãi và xem danh mục giày",
                null,
                List.of(
                        new GroupPermission(0L, 0L, AppModule.PROMOTION, true, true, true, false),
                        new GroupPermission(0L, 0L, AppModule.CATALOG, true, false, false, false)
                )
        );
        assertEquals("NQ001", mktGroup.code());
        assertFalse(mktGroup.systemGroup());

        // 3. Create an employee + account directly assigned to the custom group
        Employee emp = ctx.getStaffService().createEmployee(
                null, "Lê Minh Marketing", "0908111222", "mkt@loopy.vn", new BigDecimal("7000000")
        );
        Account acc = ctx.getStaffService().createAccountWithGroup(emp.id(), "mkt_intern", "mkt123456", mktGroup.id());
        assertEquals(mktGroup.id(), acc.permissionGroupId());
        assertEquals("Thực tập sinh Marketing", acc.effectiveGroupDisplayName());

        // 4. Deleting a group that still has assigned accounts must be blocked
        assertThrows(BusinessException.class, () -> ctx.getPermissionService().deleteGroup(mktGroup.id()));
        ctx.getAuthService().logout();

        // 5. Log in as the custom-group user -> verify exact granted & denied permissions
        AuthenticatedUser principal = ctx.getAuthService().login("mkt_intern", "mkt123456");
        assertEquals("Thực tập sinh Marketing", principal.effectiveGroupDisplayName());
        assertTrue(ctx.getSessionContext().hasPermission(AppModule.PROMOTION, PermissionAction.CREATE));
        assertFalse(ctx.getSessionContext().hasPermission(AppModule.PROMOTION, PermissionAction.DELETE));
        assertTrue(ctx.getSessionContext().hasPermission(AppModule.CATALOG, PermissionAction.VIEW));
        assertFalse(ctx.getSessionContext().hasPermission(AppModule.CATALOG, PermissionAction.CREATE));
        assertFalse(ctx.getSessionContext().hasPermission(AppModule.CUSTOMER, PermissionAction.VIEW));

        // Can create a promotion
        Promotion mktPromo = ctx.getPromotionService().createPromotion(
                "MKT-CUSTOM", "Custom Group Promo", PromotionScope.ORDER, DiscountType.FIXED_AMOUNT,
                new BigDecimal("15000"), BigDecimal.ZERO, null, null,
                LocalDateTime.now(), LocalDateTime.now().plusDays(7), List.of()
        );
        // Cannot delete promotion (DELETE=false) and cannot create customer
        assertThrows(AuthorizationException.class, () -> ctx.getPromotionService().deletePromotion(mktPromo.id()));
        assertThrows(AuthorizationException.class, () ->
                ctx.getCustomerService().createCustomer(null, "Khách Bị Chặn", "0909333444", "Q.3")
        );
        ctx.getAuthService().logout();

        // 6. Admin cleans up: updates group info, reassigns account to ACCOUNTANT, deletes custom group
        ctx.getAuthService().login("admin", "admin123");
        PermissionGroup renamed = ctx.getPermissionService().updateGroupInfo(
                mktGroup.id(), "Chuyên viên Marketing", "Cập nhật mô tả", true
        );
        assertEquals("Chuyên viên Marketing", renamed.name());

        PermissionGroup accountantGroup = ctx.getPermissionService().listGroups("ACCOUNTANT", true).getFirst();
        ctx.getStaffService().updateAccountGroupAndStatus(acc.id(), accountantGroup.id(), true);

        // Now zero accounts belong to mktGroup -> deletion succeeds cleanly
        ctx.getPermissionService().deleteGroup(mktGroup.id());
        assertTrue(ctx.getPermissionGroupRepository().findById(mktGroup.id()).isEmpty());

        // Cleanup created promo
        assertTrue(ctx.getPromotionService().deletePromotion(mktPromo.id()));
        ctx.getAuthService().logout();
    }
}
