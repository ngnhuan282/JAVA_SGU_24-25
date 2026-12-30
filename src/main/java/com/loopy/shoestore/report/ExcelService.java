package com.loopy.shoestore.report;

import com.loopy.shoestore.common.BusinessException;
import com.loopy.shoestore.domain.Brand;
import com.loopy.shoestore.domain.Category;
import com.loopy.shoestore.domain.Product;
import com.loopy.shoestore.service.CatalogService;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Styled Excel (.xlsx) exporter (preserving true numeric & currency types)
 * and row-validated catalog importer that reports per-row errors instead of crashing mid-file.
 */
public class ExcelService {

    public record RowError(int rowNumber, String reason) {
    }

    public record CatalogImportReport(
            int totalDataRows,
            int createdProducts,
            int createdVariants,
            int skippedDuplicates,
            List<RowError> errors
    ) {
        public boolean hasErrors() {
            return !errors.isEmpty();
        }
    }

    public void exportTable(String sheetName, List<String> headers, List<List<Object>> rows, Path outputFile) {
        try {
            if (outputFile.getParent() != null) {
                Files.createDirectories(outputFile.getParent());
            }

            try (Workbook wb = new XSSFWorkbook()) {
                Sheet sheet = wb.createSheet(sheetName == null || sheetName.isBlank() ? "Export" : sheetName);

                CellStyle headerStyle = wb.createCellStyle();
                Font headerFont = wb.createFont();
                headerFont.setBold(true);
                headerFont.setColor(IndexedColors.WHITE.getIndex());
                headerStyle.setFont(headerFont);
                headerStyle.setFillForegroundColor(IndexedColors.TEAL.getIndex());
                headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
                headerStyle.setBorderBottom(BorderStyle.THIN);

                DataFormat dataFormat = wb.createDataFormat();
                CellStyle numberStyle = wb.createCellStyle();
                numberStyle.setDataFormat(dataFormat.getFormat("#,##0"));

                CellStyle decimalStyle = wb.createCellStyle();
                decimalStyle.setDataFormat(dataFormat.getFormat("#,##0.##"));

                // Header row
                Row headerRow = sheet.createRow(0);
                for (int c = 0; c < headers.size(); c++) {
                    Cell cell = headerRow.createCell(c);
                    cell.setCellValue(headers.get(c));
                    cell.setCellStyle(headerStyle);
                }

                // Data rows (preserve real numbers instead of writing scientific notation or text)
                for (int r = 0; r < rows.size(); r++) {
                    Row row = sheet.createRow(r + 1);
                    List<Object> rowValues = rows.get(r);
                    for (int c = 0; c < rowValues.size(); c++) {
                        Cell cell = row.createCell(c);
                        Object val = rowValues.get(c);
                        if (val == null) {
                            cell.setCellValue("");
                        } else if (val instanceof BigDecimal bd) {
                            cell.setCellValue(bd.doubleValue());
                            cell.setCellStyle(numberStyle);
                        } else if (val instanceof Integer || val instanceof Long) {
                            cell.setCellValue(((Number) val).longValue());
                            cell.setCellStyle(numberStyle);
                        } else if (val instanceof Number n) {
                            cell.setCellValue(n.doubleValue());
                            cell.setCellStyle(decimalStyle);
                        } else {
                            cell.setCellValue(val.toString());
                        }
                    }
                }

                for (int c = 0; c < headers.size(); c++) {
                    sheet.autoSizeColumn(c);
                }

                try (OutputStream out = Files.newOutputStream(outputFile)) {
                    wb.write(out);
                }
            }
        } catch (Exception ex) {
            throw new BusinessException("Lỗi xuất file Excel: " + ex.getMessage(), ex);
        }
    }

    /**
     * Imports shoe models and variants from Excel with strict per-row validation.
     * Expected columns (0..9):
     * 0: Code (SPxxx) | 1: Name | 2: Brand | 3: Category | 4: Color | 5: Size
     * 6: CostPrice    | 7: SellingPrice | 8: InitialStock | 9: Material
     */
    public CatalogImportReport importCatalogVariants(Path excelFile, CatalogService catalogService) {
        int totalRows = 0;
        int createdProducts = 0;
        int createdVariants = 0;
        int skippedDuplicates = 0;
        List<RowError> errors = new ArrayList<>();

        Map<String, Brand> brandCache = new HashMap<>();
        for (Brand b : catalogService.listBrands(false)) {
            brandCache.put(b.name().toLowerCase(), b);
        }
        Map<String, Category> categoryCache = new HashMap<>();
        for (Category c : catalogService.listCategories(false)) {
            categoryCache.put(c.name().toLowerCase(), c);
        }
        Map<String, Product> productCache = new HashMap<>();
        for (Product p : catalogService.searchProducts(null, null, null, false, 0, 10_000).items()) {
            productCache.put(p.code().toUpperCase(), p);
        }

        try (InputStream in = Files.newInputStream(excelFile);
             Workbook wb = new XSSFWorkbook(in)) {
            Sheet sheet = wb.getSheetAt(0);
            for (int r = 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null || isRowBlank(row)) {
                    continue;
                }
                totalRows++;
                int displayRow = r + 1;

                try {
                    String code = readString(row.getCell(0)).toUpperCase();
                    String name = readString(row.getCell(1));
                    String brandName = readString(row.getCell(2));
                    String categoryName = readString(row.getCell(3));
                    String color = readString(row.getCell(4));
                    int size = readInt(row.getCell(5), "Kích thước");
                    BigDecimal costPrice = readBigDecimal(row.getCell(6), "Giá vốn");
                    BigDecimal sellingPrice = readBigDecimal(row.getCell(7), "Giá bán");
                    int initialStock = readInt(row.getCell(8), "Tồn kho ban đầu");
                    String material = readString(row.getCell(9));

                    if (code.isBlank() || name.isBlank() || brandName.isBlank() || categoryName.isBlank() || color.isBlank()) {
                        errors.add(new RowError(displayRow, "Thiếu thông tin bắt buộc (Mã SP, Tên SP, Thương hiệu, Loại hoặc Màu sắc)."));
                        continue;
                    }

                    Brand brand = brandCache.computeIfAbsent(brandName.toLowerCase(), k -> catalogService.createBrand(brandName));
                    Category category = categoryCache.computeIfAbsent(categoryName.toLowerCase(), k -> catalogService.createCategory(categoryName));

                    Product product = productCache.get(code);
                    if (product == null) {
                        product = catalogService.createProduct(code, name, brand.id(), category.id(), material, categoryName, null, null);
                        productCache.put(code, product);
                        createdProducts++;
                    }

                    boolean exists = catalogService.listVariantsByProduct(product.id(), false).stream()
                            .anyMatch(v -> v.color().equalsIgnoreCase(color) && v.size() == size);
                    if (exists) {
                        skippedDuplicates++;
                        continue;
                    }

                    catalogService.createVariant(
                            product.id(), null, null, color, size, costPrice, sellingPrice, initialStock, 5
                    );
                    createdVariants++;
                } catch (Exception rowEx) {
                    errors.add(new RowError(displayRow, rowEx.getMessage()));
                }
            }
        } catch (Exception ex) {
            throw new BusinessException("Không thể đọc file Excel: " + ex.getMessage(), ex);
        }

        return new CatalogImportReport(totalRows, createdProducts, createdVariants, skippedDuplicates, errors);
    }

    private static boolean isRowBlank(Row row) {
        for (int c = 0; c < 9; c++) {
            if (!readString(row.getCell(c)).isBlank()) {
                return false;
            }
        }
        return true;
    }

    private static String readString(Cell cell) {
        if (cell == null) {
            return "";
        }
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue().trim();
            case NUMERIC -> BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            default -> "";
        };
    }

    private static int readInt(Cell cell, String field) {
        if (cell == null) {
            throw new IllegalArgumentException(field + " không được để trống.");
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            return (int) Math.round(cell.getNumericCellValue());
        }
        String raw = readString(cell);
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(field + " phải là số nguyên hợp lệ (giá trị: '" + raw + "').");
        }
    }

    private static BigDecimal readBigDecimal(Cell cell, String field) {
        if (cell == null) {
            throw new IllegalArgumentException(field + " không được để trống.");
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            return BigDecimal.valueOf(cell.getNumericCellValue());
        }
        String raw = readString(cell).replace(",", "").replace(".", "");
        try {
            return new BigDecimal(raw);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(field + " phải là số tiền hợp lệ (giá trị: '" + raw + "').");
        }
    }
}
