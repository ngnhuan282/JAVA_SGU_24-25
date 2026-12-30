package com.loopy.shoestore.integration;

import com.loopy.shoestore.common.BusinessException;
import com.loopy.shoestore.common.InsufficientStockException;
import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.config.AppConfig;
import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.domain.AuditLog;
import com.loopy.shoestore.domain.CashShift;
import com.loopy.shoestore.domain.CreateOrderRequest;
import com.loopy.shoestore.domain.MovementType;
import com.loopy.shoestore.domain.OrderLineInput;
import com.loopy.shoestore.domain.OrderStatus;
import com.loopy.shoestore.domain.PaymentMethod;
import com.loopy.shoestore.domain.ProductVariant;
import com.loopy.shoestore.domain.PurchaseLineInput;
import com.loopy.shoestore.domain.PurchaseOrder;
import com.loopy.shoestore.domain.PurchaseOrderStatus;
import com.loopy.shoestore.domain.ShiftStatus;
import com.loopy.shoestore.domain.ShiftSummary;
import com.loopy.shoestore.domain.StockMovement;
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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers(disabledWithoutDocker = true)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class Phase2TransactionsTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("loopy_phase2_test")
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
    void purchaseOrder_draftThenComplete_updatesStockWeightedAverageCostAndLedger() {
        ctx.getAuthService().login("warehouse", "warehouse123");

        // Variant #4 (Adidas Ultraboost Trắng 40): seeded stock=10, cost=1,800,000.00
        ProductVariant before = ctx.getProductVariantRepository().findById(4L).orElseThrow();
        assertEquals(10, before.stockQuantity());
        assertEquals(new BigDecimal("1800000.00"), before.costPrice());

        PurchaseOrder draft = ctx.getPurchaseOrderService().createDraft(
                1L,
                List.of(new PurchaseLineInput(4L, 10, new BigDecimal("2000000.00"))),
                "Nhập bổ sung Adidas Ultraboost"
        );
        assertEquals(PurchaseOrderStatus.DRAFT, draft.status());
        // DRAFT must NOT touch stock
        assertEquals(10, ctx.getProductVariantRepository().findById(4L).orElseThrow().stockQuantity());

        PurchaseOrder completed = ctx.getPurchaseOrderService().completePurchaseOrder(draft.id());
        assertEquals(PurchaseOrderStatus.COMPLETED, completed.status());

        ProductVariant after = ctx.getProductVariantRepository().findById(4L).orElseThrow();
        assertEquals(20, after.stockQuantity());
        // (10 * 1,800,000 + 10 * 2,000,000) / 20 = 1,900,000.00
        assertEquals(new BigDecimal("1900000.00"), after.costPrice());

        List<StockMovement> movements = ctx.getStockMovementRepository().findByReferenceCode(completed.poCode());
        assertEquals(1, movements.size());
        assertEquals(MovementType.IMPORT, movements.get(0).movementType());
        assertEquals(10, movements.get(0).quantityChange());
        assertEquals(20, movements.get(0).balanceAfter());

        ctx.getAuthService().logout();
    }

    @Test
    @Order(2)
    void createOrder_rollsBackCompletelyWhenAnyItemIsOutOfStock() {
        ctx.getAuthService().login("sales", "sales123");

        int variant1StockBefore = ctx.getProductVariantRepository().findById(1L).orElseThrow().stockQuantity();
        int voucherUsedBefore = ctx.getPromotionRepository().findByCode("LOOPY50K").orElseThrow().usedCount();
        long orderCountBefore = ctx.getJdbcHelper().queryForLong("SELECT COUNT(*) FROM orders");

        // Variant #1 has 12 pairs, Variant #6 only has 2 pairs -> requesting 99 triggers InsufficientStockException
        CreateOrderRequest req = new CreateOrderRequest(
                1L,
                PaymentMethod.BANK_TRANSFER,
                null,
                "LOOPY50K",
                "Rollback test",
                List.of(
                        new OrderLineInput(1L, 2),
                        new OrderLineInput(6L, 99)
                )
        );

        assertThrows(InsufficientStockException.class, () -> ctx.getOrderService().createOrder(req));

        // Verify 100% atomic rollback
        assertEquals(variant1StockBefore, ctx.getProductVariantRepository().findById(1L).orElseThrow().stockQuantity());
        assertEquals(voucherUsedBefore, ctx.getPromotionRepository().findByCode("LOOPY50K").orElseThrow().usedCount());
        assertEquals(orderCountBefore, ctx.getJdbcHelper().queryForLong("SELECT COUNT(*) FROM orders"));

        ctx.getAuthService().logout();
    }

    @Test
    @Order(3)
    void concurrentOrders_fiveThreadsBuyingTwoRemainingPairs_exactlyTwoSucceedAndStockIsZero() throws Exception {
        ctx.getAuthService().login("sales", "sales123");

        // Variant #6 (ADID-UB23-BLK-42) starts with stock_quantity = 2
        ProductVariant target = ctx.getProductVariantRepository().findById(6L).orElseThrow();
        assertEquals(2, target.stockQuantity());

        int threadCount = 5;
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);

        AtomicInteger successCount = new AtomicInteger();
        AtomicInteger insufficientCount = new AtomicInteger();
        AtomicInteger unexpectedErrorCount = new AtomicInteger();

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            futures.add(pool.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    CreateOrderRequest req = new CreateOrderRequest(
                            null,
                            PaymentMethod.BANK_TRANSFER,
                            null,
                            null,
                            "Concurrent POS checkout",
                            List.of(new OrderLineInput(6L, 1))
                    );
                    ctx.getOrderService().createOrder(req);
                    successCount.incrementAndGet();
                } catch (InsufficientStockException expected) {
                    insufficientCount.incrementAndGet();
                } catch (Exception unexpected) {
                    unexpected.printStackTrace();
                    unexpectedErrorCount.incrementAndGet();
                }
            }));
        }

        readyLatch.await();
        startLatch.countDown();
        for (Future<?> f : futures) {
            f.get();
        }
        pool.shutdown();

        assertEquals(0, unexpectedErrorCount.get(), "No unexpected DB/deadlock/duplicate-key errors allowed");
        assertEquals(2, successCount.get(), "Exactly 2 concurrent orders must succeed");
        assertEquals(3, insufficientCount.get(), "Exactly 3 concurrent orders must fail with InsufficientStockException");

        ProductVariant after = ctx.getProductVariantRepository().findById(6L).orElseThrow();
        assertEquals(0, after.stockQuantity(), "Stock must be exactly 0 and never negative");

        PageResult<StockMovement> ledger = ctx.getStockMovementRepository().search(6L, MovementType.SALE, null, null, 0, 10);
        assertEquals(2, ledger.totalElements());
        List<Integer> balances = ledger.items().stream().map(StockMovement::balanceAfter).sorted().toList();
        assertEquals(List.of(0, 1), balances, "Row-locked stock movements must record sequential balances 1 -> 0");

        ctx.getAuthService().logout();
    }

    @Test
    @Order(4)
    void sizeExchange_swapsStockUpdatesOrderItemsAndRecordsAuditAndLedger() {
        ctx.getAuthService().login("sales", "sales123");

        // Variant #1 (Nike Air Max Đen 41, stock=12) and Variant #2 (Nike Air Max Đen 42, stock=14)
        int stock41Before = ctx.getProductVariantRepository().findById(1L).orElseThrow().stockQuantity();
        int stock42Before = ctx.getProductVariantRepository().findById(2L).orElseThrow().stockQuantity();

        // Buy 2 pairs of Size 41 (with active 10% KM-NIKE10 product discount)
        com.loopy.shoestore.domain.Order order = ctx.getOrderService().createOrder(new CreateOrderRequest(
                null,
                PaymentMethod.BANK_TRANSFER,
                null,
                null,
                "Khách mua 2 đôi size 41",
                List.of(new OrderLineInput(1L, 2))
        ));
        assertEquals(new BigDecimal("4500000.00"), order.totalAmount());

        // Exchange 1 pair from size 41 -> size 42 (partial split)
        com.loopy.shoestore.domain.Order afterPartial = ctx.getOrderService().exchangeShoeSize(
                order.id(), 1L, 2L, 1, "Khách mang hơi chật, đổi lên size 42"
        );
        assertEquals(2, afterPartial.items().size());
        assertEquals(stock41Before - 1, ctx.getProductVariantRepository().findById(1L).orElseThrow().stockQuantity());
        assertEquals(stock42Before - 1, ctx.getProductVariantRepository().findById(2L).orElseThrow().stockQuantity());

        // Exchange remaining 1 pair from size 41 -> size 42 (merges cleanly into size 42 line item = qty 2)
        com.loopy.shoestore.domain.Order afterFull = ctx.getOrderService().exchangeShoeSize(
                order.id(), 1L, 2L, 1, "Đổi nốt đôi thứ 2 sang size 42"
        );
        assertEquals(1, afterFull.items().size());
        assertEquals(2L, afterFull.items().get(0).variantId());
        assertEquals(2, afterFull.items().get(0).quantity());
        assertEquals(new BigDecimal("4500000.00"), afterFull.items().get(0).lineTotal());

        assertEquals(stock41Before, ctx.getProductVariantRepository().findById(1L).orElseThrow().stockQuantity());
        assertEquals(stock42Before - 2, ctx.getProductVariantRepository().findById(2L).orElseThrow().stockQuantity());

        List<StockMovement> orderMovements = ctx.getStockMovementRepository().findByReferenceCode(order.orderCode());
        assertTrue(orderMovements.stream().anyMatch(m -> m.movementType() == MovementType.SIZE_EXCHANGE_IN));
        assertTrue(orderMovements.stream().anyMatch(m -> m.movementType() == MovementType.SIZE_EXCHANGE_OUT));

        ctx.getAuthService().logout();
    }

    @Test
    @Order(5)
    void cashShift_openSellCashAndTransferCancelAndClose_reconcilesExactCashDrawer() {
        ctx.getAuthService().login("sales", "sales123");

        CashShift shift = ctx.getShiftService().openShift(new BigDecimal("2000000.00"), "Mở ca sáng");
        assertEquals(ShiftStatus.OPEN, shift.status());

        // Cannot open a 2nd concurrent shift for the same cashier
        assertThrows(BusinessException.class, () ->
                ctx.getShiftService().openShift(new BigDecimal("1000000.00"), "Duplicate shift"));

        // Order A: CASH 1,700,000 (Bata Classic Loafer Xám 41, variant #16)
        com.loopy.shoestore.domain.Order cashOrder = ctx.getOrderService().createOrder(new CreateOrderRequest(
                1L, PaymentMethod.CASH, new BigDecimal("2000000.00"), null, "Tiền mặt",
                List.of(new OrderLineInput(16L, 1))
        ));
        assertEquals(shift.id(), cashOrder.shiftId());
        assertEquals(new BigDecimal("300000.00"), cashOrder.changeAmount());

        // Order B: BANK_TRANSFER 1,700,000 - 50,000 (LOOPY50K) = 1,650,000 (variant #17)
        com.loopy.shoestore.domain.Order bankOrder = ctx.getOrderService().createOrder(new CreateOrderRequest(
                null, PaymentMethod.BANK_TRANSFER, null, "LOOPY50K", "VietQR",
                List.of(new OrderLineInput(17L, 1))
        ));
        assertEquals(new BigDecimal("1650000.00"), bankOrder.totalAmount());

        // Order C: CASH 900,000 (variant #8) -> then cancelled by ADMIN
        int stock8Before = ctx.getProductVariantRepository().findById(8L).orElseThrow().stockQuantity();
        com.loopy.shoestore.domain.Order cancelledCashOrder = ctx.getOrderService().createOrder(new CreateOrderRequest(
                null, PaymentMethod.CASH, new BigDecimal("1000000.00"), null, "Sẽ hủy",
                List.of(new OrderLineInput(8L, 1))
        ));
        assertEquals(stock8Before - 1, ctx.getProductVariantRepository().findById(8L).orElseThrow().stockQuantity());

        // Admin cancels Order C -> stock restored and excluded from shift cash drawer
        ctx.getAuthService().logout();
        ctx.getAuthService().login("admin", "admin123");
        com.loopy.shoestore.domain.Order cancelled = ctx.getOrderService().cancelOrder(cancelledCashOrder.id(), "Khách đổi ý");
        assertEquals(OrderStatus.CANCELLED, cancelled.status());
        assertEquals(stock8Before, ctx.getProductVariantRepository().findById(8L).orElseThrow().stockQuantity());

        // Sales closes shift with actual cash 3,650,000 (expected = 2,000,000 + 1,700,000 = 3,700,000 -> variance = -50,000)
        ctx.getAuthService().logout();
        ctx.getAuthService().login("sales", "sales123");
        ShiftSummary closedSummary = ctx.getShiftService().closeShift(shift.id(), new BigDecimal("3650000.00"), "Thiếu 50k tiền lẻ");

        assertEquals(ShiftStatus.CLOSED, closedSummary.shift().status());
        assertEquals(2, closedSummary.completedOrders());
        assertEquals(1, closedSummary.cancelledOrders());
        assertEquals(new BigDecimal("1700000.00"), closedSummary.cashSales());
        assertEquals(new BigDecimal("1650000.00"), closedSummary.bankTransferSales());
        assertEquals(new BigDecimal("3350000.00"), closedSummary.totalRevenue());
        assertEquals(new BigDecimal("3700000.00"), closedSummary.expectedCash());
        assertEquals(new BigDecimal("-50000.00"), closedSummary.shift().variance());

        // Verify SHIFT_CLOSED & ORDER_CANCELLED & ORDER_SIZE_EXCHANGED were audited
        ctx.getAuthService().logout();
        ctx.getAuthService().login("admin", "admin123");
        PageResult<AuditLog> shiftAudits = ctx.getAuditService().searchLogs(null, "SHIFT_CLOSED", "CASH_SHIFT", null, null, 0, 10);
        assertEquals(1, shiftAudits.totalElements());
        PageResult<AuditLog> exchangeAudits = ctx.getAuditService().searchLogs(null, "ORDER_SIZE_EXCHANGED", "ORDER", null, null, 0, 10);
        assertEquals(2, exchangeAudits.totalElements());
    }
}
