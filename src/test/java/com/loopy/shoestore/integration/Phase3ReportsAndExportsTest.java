package com.loopy.shoestore.integration;

import com.loopy.shoestore.config.AppConfig;
import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.domain.CreateOrderRequest;
import com.loopy.shoestore.domain.DashboardKpi;
import com.loopy.shoestore.domain.OrderLineInput;
import com.loopy.shoestore.domain.PaymentMethod;
import com.loopy.shoestore.domain.ProductVariant;
import com.loopy.shoestore.domain.PurchaseLineInput;
import com.loopy.shoestore.domain.PurchaseOrder;
import com.loopy.shoestore.domain.RevenuePoint;
import com.loopy.shoestore.domain.ShiftSummary;
import com.loopy.shoestore.domain.TopSellingProduct;
import com.loopy.shoestore.report.BarcodeLabelService;
import com.loopy.shoestore.report.ExcelService;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers(disabledWithoutDocker = true)
class Phase3ReportsAndExportsTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("loopy_phase3_test")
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
    void analyticsQueries_preventCartesianMultiplicationAndComputeExactGrossProfit() {
        ctx.getAuthService().login("admin", "admin123");
        LocalDate today = LocalDate.now();

        // Create TWO completed purchase orders on the SAME DAY
        PurchaseOrder po1 = ctx.getPurchaseOrderService().completePurchaseOrder(
                ctx.getPurchaseOrderService().createDraft(1L, List.of(new PurchaseLineInput(16L, 2, new BigDecimal("1050000.00"))), "PO1").id()
        );
        PurchaseOrder po2 = ctx.getPurchaseOrderService().completePurchaseOrder(
                ctx.getPurchaseOrderService().createDraft(2L, List.of(new PurchaseLineInput(17L, 3, new BigDecimal("1050000.00"))), "PO2").id()
        );
        BigDecimal expectedImportToday = po1.totalAmount().add(po2.totalAmount()); // 2,100,000 + 3,150,000 = 5,250,000

        // Create TWO completed orders on the SAME DAY (no promo on Bata variants 16 & 17: sell 1,700,000, cost 1,050,000)
        com.loopy.shoestore.domain.Order o1 = ctx.getOrderService().createOrder(new CreateOrderRequest(
                null, PaymentMethod.BANK_TRANSFER, null, null, "Order 1",
                List.of(new OrderLineInput(16L, 1), new OrderLineInput(17L, 1))
        ));
        com.loopy.shoestore.domain.Order o2 = ctx.getOrderService().createOrder(new CreateOrderRequest(
                null, PaymentMethod.CASH, new BigDecimal("2000000"), null, "Order 2",
                List.of(new OrderLineInput(16L, 1))
        ));

        // Expected today: 3 pairs Bata sold -> Revenue = 5,100,000, COGS = 3,150,000, Gross Profit = 1,950,000
        List<RevenuePoint> daily = ctx.getReportService().getDailyRevenue(today, today);
        assertEquals(1, daily.size());
        RevenuePoint pt = daily.get(0);
        assertEquals(2, pt.orderCount());
        assertEquals(o1.totalAmount().add(o2.totalAmount()), pt.revenue());
        assertEquals(new BigDecimal("5100000.00"), pt.revenue());
        assertEquals(new BigDecimal("3150000.00"), pt.cogs());
        assertEquals(new BigDecimal("1950000.00"), pt.grossProfit());
        assertEquals(expectedImportToday, pt.importExpense());

        DashboardKpi kpi = ctx.getReportService().getDashboardKpi(today);
        assertEquals(new BigDecimal("5100000.00"), kpi.todayRevenue());
        assertEquals(2, kpi.todayOrders());
        assertTrue(kpi.lowStockSkuCount() >= 2);

        List<TopSellingProduct> top = ctx.getReportService().getTopSellingProducts(today, today, 5);
        assertFalse(top.isEmpty());
        assertEquals("SP007", top.get(0).productCode());
        assertEquals(3, top.get(0).unitsSold());

        List<RevenuePoint> monthly = ctx.getReportService().getMonthlyRevenue(today.getYear());
        assertEquals(12, monthly.size());
    }

    @Test
    void pdfAndBarcodeServices_generateValidPdfDocuments(@TempDir Path tempDir) throws Exception {
        ctx.getAuthService().login("admin", "admin123");

        // Order #2 is seeded BANK_TRANSFER -> embeds VietQR image in invoice PDF
        com.loopy.shoestore.domain.Order bankOrder = ctx.getOrderService().getOrder(2L);
        Path invoicePdf = tempDir.resolve("invoice.pdf");
        ctx.getPdfReportService().exportOrderInvoice(bankOrder, invoicePdf);
        assertValidPdf(invoicePdf);

        PurchaseOrder po = ctx.getPurchaseOrderService().getPurchaseOrder(1L);
        Path poPdf = tempDir.resolve("purchase_order.pdf");
        ctx.getPdfReportService().exportPurchaseOrder(po, poPdf);
        assertValidPdf(poPdf);

        ShiftSummary shiftSummary = ctx.getShiftService().getShiftSummary(1L);
        Path shiftPdf = tempDir.resolve("shift_report.pdf");
        ctx.getPdfReportService().exportShiftReport(shiftSummary, shiftPdf);
        assertValidPdf(shiftPdf);

        ProductVariant variant = ctx.getProductVariantRepository().findById(1L).orElseThrow();
        Path labelPdf = tempDir.resolve("barcode_labels.pdf");
        ctx.getBarcodeLabelService().exportBarcodeLabels(
                List.of(new BarcodeLabelService.LabelRequest(variant, 4)), labelPdf
        );
        assertValidPdf(labelPdf);
    }

    @Test
    void excelService_exportsWorkbookAndImportsWithPerRowValidationReport(@TempDir Path tempDir) throws Exception {
        ctx.getAuthService().login("admin", "admin123");

        // 1. Test styled Excel export
        Path exported = tempDir.resolve("export.xlsx");
        ctx.getExcelService().exportTable(
                "Test",
                List.of("SKU", "Số lượng", "Giá bán"),
                List.of(List.of("NIKE-AM90-BLK-42", 14, new BigDecimal("2500000.00"))),
                exported
        );
        assertTrue(Files.exists(exported) && Files.size(exported) > 1000);

        // 2. Test row-validated catalog import (2 valid rows + 1 duplicate + 1 invalid size row)
        Path importFile = tempDir.resolve("import_catalog.xlsx");
        try (Workbook wb = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(importFile)) {
            Sheet sheet = wb.createSheet("Catalog");
            Row header = sheet.createRow(0);
            String[] cols = {"Mã SP", "Tên SP", "Thương hiệu", "Loại", "Màu", "Size", "Giá vốn", "Giá bán", "Tồn", "Chất liệu"};
            for (int i = 0; i < cols.length; i++) header.createCell(i).setCellValue(cols[i]);

            writeImportRow(sheet.createRow(1), "SP090", "Vans Old Skool", "Vans", "Sneaker", "Đen", 41, 900000, 1500000, 10, "Canvas");
            writeImportRow(sheet.createRow(2), "SP090", "Vans Old Skool", "Vans", "Sneaker", "Đen", 42, 900000, 1500000, 8, "Canvas");
            // Duplicate of row 1
            writeImportRow(sheet.createRow(3), "SP090", "Vans Old Skool", "Vans", "Sneaker", "Đen", 41, 900000, 1500000, 5, "Canvas");
            // Invalid size = 99 (out of 20..55 range)
            writeImportRow(sheet.createRow(4), "SP090", "Vans Old Skool", "Vans", "Sneaker", "Trắng", 99, 900000, 1500000, 5, "Canvas");
            wb.write(out);
        }

        ExcelService.CatalogImportReport report = ctx.getExcelService().importCatalogVariants(importFile, ctx.getCatalogService());
        assertEquals(4, report.totalDataRows());
        assertEquals(1, report.createdProducts());
        assertEquals(2, report.createdVariants());
        assertEquals(1, report.skippedDuplicates());
        assertEquals(1, report.errors().size());
        assertEquals(5, report.errors().get(0).rowNumber());
    }

    private static void writeImportRow(Row row, String code, String name, String brand, String cat,
                                       String color, int size, double cost, double sell, int stock, String material) {
        row.createCell(0).setCellValue(code);
        row.createCell(1).setCellValue(name);
        row.createCell(2).setCellValue(brand);
        row.createCell(3).setCellValue(cat);
        row.createCell(4).setCellValue(color);
        row.createCell(5).setCellValue(size);
        row.createCell(6).setCellValue(cost);
        row.createCell(7).setCellValue(sell);
        row.createCell(8).setCellValue(stock);
        row.createCell(9).setCellValue(material);
    }

    private static void assertValidPdf(Path file) throws Exception {
        assertTrue(Files.exists(file), "PDF file must exist: " + file);
        byte[] bytes = Files.readAllBytes(file);
        assertTrue(bytes.length > 2000, "PDF file must not be empty");
        String header = new String(bytes, 0, 5, StandardCharsets.US_ASCII);
        assertEquals("%PDF-", header);
    }
}
