package com.loopy.shoestore.ui.catalog;

import com.formdev.flatlaf.FlatClientProperties;
import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.domain.Brand;
import com.loopy.shoestore.domain.Category;
import com.loopy.shoestore.domain.Product;
import com.loopy.shoestore.domain.ProductVariant;
import com.loopy.shoestore.domain.Role;
import com.loopy.shoestore.domain.VariantFilter;
import com.loopy.shoestore.report.BarcodeLabelService;
import com.loopy.shoestore.report.ExcelService;
import com.loopy.shoestore.ui.common.AsyncTask;
import com.loopy.shoestore.ui.common.StyledDialog;
import com.loopy.shoestore.ui.common.UiUtils;
import com.loopy.shoestore.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Clean White-Card Shoe Catalog & SKU Variant Matrix Manager modeled on modern inventory suites:
 * - Floating white action toolbar (vertical crisp SVG buttons on left + search/refresh on right)
 * - Integrated brand/category/low-stock filter header seamlessly above the rounded white table card
 * - Corporate Sky-Blue banner modal dialogs for New Product, Bulk Matrix, Edit SKU, and Brand/Category
 */
public class CatalogPanel extends JPanel {

    private final AppContext context;

    private final JTextField txtKeyword = UiUtils.searchField("Tìm tên giày, SKU, mã vạch...");
    private final JComboBox<Object> cboBrandFilter = new JComboBox<>();
    private final JComboBox<Object> cboCategoryFilter = new JComboBox<>();
    private final JCheckBox chkLowStock = new JCheckBox("Chỉ hiện sắp hết hàng");

    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{"SKU", "Barcode", "Mẫu giày", "Thương hiệu", "Loại", "Màu", "Size", "Giá vốn", "Giá bán", "Tồn", "Ngưỡng"}, 0
    ) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable table = new JTable(model);
    private List<ProductVariant> displayedVariants = List.of();
    private List<Brand> brands = List.of();
    private List<Category> categories = List.of();

    public CatalogPanel(AppContext context) {
        this.context = context;
        UiUtils.applyCanvasBackground(this);
        setLayout(new MigLayout("insets 16, gap 14, fill", "[grow]", "[][grow]"));
        initUi();
    }

    private void initUi() {
        Role role = context.getSessionContext().getCurrentUser().map(u -> u.role()).orElse(Role.SALES_STAFF);
        boolean canEdit = role == Role.ADMIN || role == Role.WAREHOUSE_STAFF;

        // 1. Floating White Function Toolbar (Exact modern icon-above-label style)
        JPanel toolbar = UiUtils.createToolbarCard();

        JPanel leftActions = new JPanel(new MigLayout("insets 0, gap 2", "[][][][][][][]"));
        leftActions.setOpaque(false);

        JButton btnNewProduct = UiUtils.toolbarActionButton("Thêm", "act-add");
        btnNewProduct.setEnabled(canEdit);
        btnNewProduct.setToolTipText("Thêm mẫu giày mới");
        btnNewProduct.addActionListener(e -> openNewProductDialog());

        JButton btnBulkGen = UiUtils.toolbarActionButton("Sinh SKU", "act-matrix");
        btnBulkGen.setEnabled(canEdit);
        btnBulkGen.setToolTipText("Sinh biến thể Size × Màu hàng loạt");
        btnBulkGen.addActionListener(e -> openBulkVariantDialog());

        JButton btnEditVariant = UiUtils.toolbarActionButton("Sửa", "act-edit");
        btnEditVariant.setEnabled(canEdit);
        btnEditVariant.setToolTipText("Cập nhật giá & ngưỡng cảnh báo SKU");
        btnEditVariant.addActionListener(e -> openEditVariantDialog());

        JButton btnBrandCat = UiUtils.toolbarActionButton("Danh mục", "act-brand");
        btnBrandCat.setEnabled(canEdit);
        btnBrandCat.setToolTipText("Thêm thương hiệu hoặc loại giày");
        btnBrandCat.addActionListener(e -> addBrandOrCategory());

        JButton btnPrintBarcode = UiUtils.toolbarActionButton("In tem", "act-barcode");
        btnPrintBarcode.setToolTipText("In tem mã vạch Code128 PDF dán hộp giày");
        btnPrintBarcode.addActionListener(e -> printSelectedBarcodeLabel());

        JButton btnImportExcel = UiUtils.toolbarActionButton("Nhập Excel", "act-excel-import");
        btnImportExcel.setEnabled(canEdit);
        btnImportExcel.addActionListener(e -> importFromExcel());

        JButton btnExportExcel = UiUtils.toolbarActionButton("Xuất Excel", "act-excel-export");
        btnExportExcel.addActionListener(e -> exportToExcel());

        leftActions.add(btnNewProduct);
        leftActions.add(btnBulkGen);
        leftActions.add(btnEditVariant);
        leftActions.add(btnBrandCat);
        leftActions.add(btnPrintBarcode);
        leftActions.add(btnImportExcel);
        leftActions.add(btnExportExcel);

        JPanel rightSearch = new JPanel(new MigLayout("insets 0, gap 8, fillx", "[grow][]", "[]"));
        rightSearch.setOpaque(false);
        txtKeyword.addActionListener(e -> searchVariants());
        JButton btnReset = UiUtils.refreshButton();
        btnReset.addActionListener(e -> {
            txtKeyword.setText("");
            cboBrandFilter.setSelectedIndex(0);
            cboCategoryFilter.setSelectedIndex(0);
            chkLowStock.setSelected(false);
            refreshData();
        });
        rightSearch.add(txtKeyword, "w 180:240:, growx, h 38!");
        rightSearch.add(btnReset, "h 38!");

        toolbar.add(leftActions);
        toolbar.add(new JLabel(), "growx");
        toolbar.add(rightSearch, "growx");
        add(toolbar, "growx, wrap");

        // 2. White Rounded Table Card with clean inline filter bar at the top
        UiUtils.styleTable(table);
        if (canEdit) {
            UiUtils.onDoubleClick(table, this::openEditVariantDialog);
        }
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Color.WHITE);

        JPanel filterStrip = new JPanel(new MigLayout("insets 10 16 10 16, gap 10, fillx", "[][][][][grow][]"));
        filterStrip.setOpaque(false);
        filterStrip.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, ThemeManager.BORDER_LIGHT));

        JLabel lblFilterTitle = new JLabel("Danh sách biến thể giày (SKU)");
        lblFilterTitle.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lblFilterTitle.setForeground(ThemeManager.BRAND_TEXT_NAVY);

        cboBrandFilter.addActionListener(e -> { if (cboBrandFilter.isPopupVisible()) searchVariants(); });
        cboCategoryFilter.addActionListener(e -> { if (cboCategoryFilter.isPopupVisible()) searchVariants(); });
        chkLowStock.setOpaque(false);
        chkLowStock.addActionListener(e -> searchVariants());

        JButton btnFilterApply = UiUtils.primaryButton("Lọc", "act-search");
        btnFilterApply.addActionListener(e -> searchVariants());

        filterStrip.add(lblFilterTitle, "gapright 12");
        filterStrip.add(cboBrandFilter, "w 165!, h 34!");
        filterStrip.add(cboCategoryFilter, "w 155!, h 34!");
        filterStrip.add(chkLowStock);
        filterStrip.add(new JLabel(), "growx");
        filterStrip.add(btnFilterApply, "h 34!");

        JPanel tableCard = UiUtils.createCard(new BorderLayout());
        tableCard.setBorder(BorderFactory.createEmptyBorder(2, 2, 6, 2));
        tableCard.add(filterStrip, BorderLayout.NORTH);
        tableCard.add(scroll, BorderLayout.CENTER);
        add(tableCard, "grow");
    }

    public void refreshData() {
        AsyncTask.run(this, () -> {
            List<Brand> bList = context.getCatalogService().listBrands(true);
            List<Category> cList = context.getCatalogService().listCategories(true);
            return new Object[]{bList, cList};
        }, res -> {
            @SuppressWarnings("unchecked")
            List<Brand> bList = (List<Brand>) res[0];
            @SuppressWarnings("unchecked")
            List<Category> cList = (List<Category>) res[1];
            brands = bList;
            categories = cList;

            cboBrandFilter.removeAllItems();
            cboBrandFilter.addItem("Tất cả thương hiệu");
            bList.forEach(cboBrandFilter::addItem);

            cboCategoryFilter.removeAllItems();
            cboCategoryFilter.addItem("Tất cả loại giày");
            cList.forEach(cboCategoryFilter::addItem);

            searchVariants();
        });
    }

    private void searchVariants() {
        String kw = txtKeyword.getText();
        Long brandId = cboBrandFilter.getSelectedItem() instanceof Brand b ? b.id() : null;
        Long catId = cboCategoryFilter.getSelectedItem() instanceof Category c ? c.id() : null;
        boolean lowOnly = chkLowStock.isSelected();

        AsyncTask.run(this, () -> {
            VariantFilter f = new VariantFilter(kw, null, brandId, catId, null, null, null, null, lowOnly, false, true);
            return context.getCatalogService().searchVariants(f, 0, 200).items();
        }, variants -> {
            displayedVariants = variants;
            model.setRowCount(0);
            for (ProductVariant v : variants) {
                model.addRow(new Object[]{
                        v.sku(), v.barcode(), v.productName(), v.brandName(), v.categoryName(),
                        v.color(), v.size(),
                        UiUtils.formatVnd(v.costPrice()),
                        UiUtils.formatVnd(v.sellingPrice()),
                        v.stockQuantity(),
                        v.minStockThreshold()
                });
            }
        });
    }

    private void openNewProductDialog() {
        JTextField txtCode = new JTextField();
        txtCode.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Để trống để tự sinh (VD: SP008)");
        JTextField txtName = new JTextField();
        txtName.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "VD: Nike Air Force 1 '07");
        JComboBox<Brand> cboBrand = new JComboBox<>(brands.toArray(Brand[]::new));
        JComboBox<Category> cboCat = new JComboBox<>(categories.toArray(Category[]::new));
        JTextField txtMaterial = new JTextField();
        txtMaterial.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "VD: Da tổng hợp, lưới Mesh...");
        JTextField txtStyle = new JTextField();
        txtStyle.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "VD: Low-top, Running...");

        JPanel form = new JPanel(new MigLayout("insets 0, gap 16 14, wrap 2, fillx", "[grow, fill][grow, fill]"));
        form.add(StyledDialog.fieldGroup("Mã sản phẩm", txtCode));
        form.add(StyledDialog.fieldGroup("Tên mẫu giày *", txtName));
        form.add(StyledDialog.fieldGroup("Thương hiệu *", cboBrand));
        form.add(StyledDialog.fieldGroup("Loại giày *", cboCat));
        form.add(StyledDialog.fieldGroup("Chất liệu", txtMaterial));
        form.add(StyledDialog.fieldGroup("Kiểu dáng", txtStyle));

        if (!StyledDialog.showConfirmForm(this, "Thêm sản phẩm mới", form, "Tạo mẫu giày", "Huỷ bỏ", 640)) {
            return;
        }
        Brand b = (Brand) cboBrand.getSelectedItem();
        Category c = (Category) cboCat.getSelectedItem();
        if (b == null || c == null) return;

        AsyncTask.run(this, () -> context.getCatalogService().createProduct(
                txtCode.getText(), txtName.getText(), b.id(), c.id(),
                txtMaterial.getText(), txtStyle.getText(), null, null
        ), created -> {
            JOptionPane.showMessageDialog(this,
                    "Đã tạo mẫu giày " + created.code() + " — " + created.name()
                            + ".\nTiếp theo bấm 'SINH SKU' để tạo nhanh ma trận Size × Màu!",
                    "Thành công", JOptionPane.INFORMATION_MESSAGE);
            searchVariants();
        });
    }

    private void openBulkVariantDialog() {
        AsyncTask.run(this, () -> context.getCatalogService().searchProducts(null, null, null, true, 0, 200).items(), products -> {
            if (products.isEmpty()) {
                JOptionPane.showMessageDialog(this, "Chưa có mẫu giày nào.", "Thông báo", JOptionPane.WARNING_MESSAGE);
                return;
            }
            JComboBox<String> cboProd = new JComboBox<>(
                    products.stream().map(p -> p.code() + " — " + p.name()).toArray(String[]::new)
            );
            JTextField txtColors = new JTextField("Đen, Trắng");
            JTextField txtSizes = new JTextField("39, 40, 41, 42, 43");
            JTextField txtCost = new JTextField("1500000");
            JTextField txtSell = new JTextField("2400000");
            JSpinner spMin = new JSpinner(new SpinnerNumberModel(5, 0, 100, 1));

            JPanel form = new JPanel(new MigLayout("insets 0, gap 16 14, wrap 2, fillx", "[grow, fill][grow, fill]"));
            form.add(StyledDialog.fieldGroup("Mẫu giày *", cboProd), "span 2");
            form.add(StyledDialog.fieldGroup("Danh sách màu (cách bởi dấu phẩy)", txtColors));
            form.add(StyledDialog.fieldGroup("Dải Size (cách bởi dấu phẩy)", txtSizes));
            form.add(StyledDialog.fieldGroup("Giá vốn mặc định (VNĐ)", txtCost));
            form.add(StyledDialog.fieldGroup("Giá bán mặc định (VNĐ)", txtSell));
            form.add(StyledDialog.fieldGroup("Ngưỡng cảnh báo tồn kho", spMin), "span 2");

            if (!StyledDialog.showConfirmForm(this, "Sinh ma trận biến thể Size × Màu", form, "Tạo cấu hình", "Huỷ bỏ", 640)) {
                return;
            }
            try {
                Product chosen = products.get(cboProd.getSelectedIndex());
                List<String> colorList = Arrays.stream(txtColors.getText().split(","))
                        .map(String::trim).filter(s -> !s.isEmpty()).toList();
                List<Integer> sizeList = Arrays.stream(txtSizes.getText().split(","))
                        .map(String::trim).filter(s -> !s.isEmpty()).map(Integer::parseInt).toList();
                BigDecimal cost = UiUtils.parseMoneyField(txtCost.getText(), "Giá vốn");
                BigDecimal sell = UiUtils.parseMoneyField(txtSell.getText(), "Giá bán");
                int minStock = (Integer) spMin.getValue();

                AsyncTask.run(this, () -> context.getCatalogService().generateVariantsBulk(
                        chosen.id(), colorList, sizeList, cost, sell, minStock
                ), result -> {
                    JOptionPane.showMessageDialog(this,
                            "Hoàn tất sinh biến thể cho " + chosen.name() + ":\n"
                                    + "• Tạo mới: " + result.createdCount() + " SKU\n"
                                    + "• Bỏ qua trùng lặp: " + result.skippedDuplicates(),
                            "Thành công", JOptionPane.INFORMATION_MESSAGE);
                    searchVariants();
                });
            } catch (Exception ex) {
                AsyncTask.handleError(this, ex);
            }
        });
    }

    private void openEditVariantDialog() {
        int row = table.getSelectedRow();
        if (row < 0 || row >= displayedVariants.size()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 biến thể giày để sửa.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        ProductVariant v = displayedVariants.get(row);
        JTextField txtSku = new JTextField(v.sku() + " — " + v.color() + " / Size " + v.size());
        txtSku.setEditable(false);
        JTextField txtCost = new JTextField(v.costPrice().toBigInteger().toString());
        JTextField txtSell = new JTextField(v.sellingPrice().toBigInteger().toString());
        JSpinner spMin = new JSpinner(new SpinnerNumberModel(v.minStockThreshold(), 0, 500, 1));
        JCheckBox chkActive = new JCheckBox("Đang kinh doanh", v.active());
        chkActive.setOpaque(false);

        JPanel form = new JPanel(new MigLayout("insets 0, gap 16 14, wrap 2, fillx", "[grow, fill][grow, fill]"));
        form.add(StyledDialog.fieldGroup("Biến thể SKU", txtSku), "span 2");
        form.add(StyledDialog.fieldGroup("Giá vốn (VNĐ)", txtCost));
        form.add(StyledDialog.fieldGroup("Giá bán (VNĐ)", txtSell));
        form.add(StyledDialog.fieldGroup("Ngưỡng cảnh báo tồn", spMin));
        form.add(StyledDialog.fieldGroup("Trạng thái", chkActive));

        if (!StyledDialog.showConfirmForm(this, "Cập nhật giá & cấu hình SKU", form, "Lưu thay đổi", "Huỷ bỏ", 560)) {
            return;
        }
        try {
            BigDecimal cost = UiUtils.parseMoneyField(txtCost.getText(), "Giá vốn");
            BigDecimal sell = UiUtils.parseMoneyField(txtSell.getText(), "Giá bán");
            int min = (Integer) spMin.getValue();
            AsyncTask.run(this, () -> context.getCatalogService().updateVariantDetails(
                    v.id(), cost, sell, min, chkActive.isSelected()
            ), updated -> {
                JOptionPane.showMessageDialog(this, "Cập nhật SKU " + updated.sku() + " thành công (đã ghi Audit Log).", "Thành công", JOptionPane.INFORMATION_MESSAGE);
                searchVariants();
            });
        } catch (Exception ex) {
            AsyncTask.handleError(this, ex);
        }
    }

    private void addBrandOrCategory() {
        JComboBox<String> cboType = new JComboBox<>(new String[]{"Thương hiệu mới", "Loại giày mới"});
        JTextField txtName = new JTextField();
        txtName.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "VD: New Balance hoặc Giày bóng rổ...");

        JPanel form = new JPanel(new MigLayout("insets 0, gap 14, wrap 1, fillx", "[grow, fill]"));
        form.add(StyledDialog.fieldGroup("Chọn loại danh mục", cboType));
        form.add(StyledDialog.fieldGroup("Tên danh mục *", txtName));

        if (!StyledDialog.showConfirmForm(this, "Quản lý Thương hiệu & Loại giày", form, "Thêm mới", "Huỷ bỏ", 440)) {
            return;
        }
        if (txtName.getText().isBlank()) return;
        int pick = cboType.getSelectedIndex();

        AsyncTask.runVoid(this, () -> {
            if (pick == 0) context.getCatalogService().createBrand(txtName.getText());
            else context.getCatalogService().createCategory(txtName.getText());
        }, () -> {
            JOptionPane.showMessageDialog(this, "Thêm danh mục thành công!", "Thành công", JOptionPane.INFORMATION_MESSAGE);
            refreshData();
        });
    }

    private void printSelectedBarcodeLabel() {
        int row = table.getSelectedRow();
        if (row < 0 || row >= displayedVariants.size()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 biến thể giày để in tem mã vạch.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        ProductVariant v = displayedVariants.get(row);
        String qtyStr = JOptionPane.showInputDialog(this, "Nhập số lượng tem cần in cho " + v.sku() + ":", "6");
        if (qtyStr == null) return;
        int copies;
        try {
            copies = Integer.parseInt(qtyStr.trim());
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "Số lượng tem không hợp lệ.", "Lỗi", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Path out = UiUtils.chooseSaveFile(this, "Tem_" + v.sku() + ".pdf", "PDF Document (*.pdf)", "pdf");
        if (out == null) return;

        AsyncTask.runVoid(this,
                () -> context.getBarcodeLabelService().exportBarcodeLabels(
                        List.of(new BarcodeLabelService.LabelRequest(v, copies)), out
                ),
                () -> UiUtils.openFileInDesktop(this, out));
    }

    private void importFromExcel() {
        Path file = UiUtils.chooseOpenExcelFile(this);
        if (file == null) return;

        AsyncTask.run(this, () -> context.getExcelService().importCatalogVariants(file, context.getCatalogService()),
                (ExcelService.CatalogImportReport report) -> {
                    StringBuilder sb = new StringBuilder();
                    sb.append("Kết quả nhập Excel (").append(report.totalDataRows()).append(" dòng):\n")
                            .append("• Mẫu giày mới: ").append(report.createdProducts()).append("\n")
                            .append("• Biến thể SKU mới: ").append(report.createdVariants()).append("\n")
                            .append("• Bỏ qua trùng: ").append(report.skippedDuplicates()).append("\n")
                            .append("• Số dòng lỗi: ").append(report.errors().size()).append("\n");
                    if (report.hasErrors()) {
                        sb.append("\nChi tiết lỗi:\n");
                        for (ExcelService.RowError err : report.errors()) {
                            sb.append(" - Dòng ").append(err.rowNumber()).append(": ").append(err.reason()).append("\n");
                        }
                    }
                    JTextArea area = new JTextArea(sb.toString(), 12, 48);
                    area.setEditable(false);
                    StyledDialog.showViewer(this, "Báo cáo nhập Excel", new JScrollPane(area), 580, 420);
                    refreshData();
                });
    }

    private void exportToExcel() {
        Path out = UiUtils.chooseSaveFile(this, "DanhSachBienTheGiay.xlsx", "Excel Workbook (*.xlsx)", "xlsx");
        if (out == null) return;

        List<String> headers = List.of("SKU", "Barcode", "Mẫu giày", "Thương hiệu", "Loại", "Màu", "Size", "Giá vốn", "Giá bán", "Tồn kho", "Ngưỡng cảnh báo");
        List<List<Object>> rows = new ArrayList<>();
        for (ProductVariant v : displayedVariants) {
            rows.add(List.of(v.sku(), v.barcode(), v.productName(), v.brandName(), v.categoryName(),
                    v.color(), v.size(), v.costPrice(), v.sellingPrice(), v.stockQuantity(), v.minStockThreshold()));
        }
        AsyncTask.runVoid(this,
                () -> context.getExcelService().exportTable("SanPham", headers, rows, out),
                () -> UiUtils.openFileInDesktop(this, out));
    }
}
