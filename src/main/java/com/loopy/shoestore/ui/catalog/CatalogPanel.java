package com.loopy.shoestore.ui.catalog;

import com.formdev.flatlaf.FlatClientProperties;
import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.Brand;
import com.loopy.shoestore.domain.Category;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.domain.Product;
import com.loopy.shoestore.domain.ProductVariant;
import com.loopy.shoestore.domain.VariantFilter;
import com.loopy.shoestore.report.BarcodeLabelService;
import com.loopy.shoestore.report.ExcelService;
import com.loopy.shoestore.ui.common.AsyncTask;
import com.loopy.shoestore.ui.common.PaginationBar;
import com.loopy.shoestore.ui.common.ProductImageStorage;
import com.loopy.shoestore.ui.common.StyledDialog;
import com.loopy.shoestore.ui.common.UiUtils;
import com.loopy.shoestore.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.Icon;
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
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Full-CRUD Shoe Catalog & SKU Variant Matrix Manager with integrated Product Image Management:
 * - Live shoe thumbnail column in table
 * - Create / Edit modal dialogs with left-side image picker (Upload / Preview / Remove)
 * - Dynamic RBAC permissions, multi-dropdown filters, barcode PDF labels, and Excel import/export
 */
public class CatalogPanel extends JPanel {

    private final AppContext context;

    private final JTextField txtKeyword = UiUtils.searchField("Tìm tên giày, SKU, mã vạch...");
    private final JComboBox<Object> cboBrandFilter = UiUtils.styleFilterCombo(new JComboBox<>());
    private final JComboBox<Object> cboCategoryFilter = UiUtils.styleFilterCombo(new JComboBox<>());
    private final JComboBox<Object> cboSizeFilter = UiUtils.styleFilterCombo(new JComboBox<>(
            new Object[]{"Tất cả Size", 36, 37, 38, 39, 40, 41, 42, 43, 44, 45}
    ));
    private final JComboBox<String> cboStatusFilter = UiUtils.styleFilterCombo(new JComboBox<>(
            new String[]{"Đang kinh doanh", "Tất cả trạng thái", "Ngừng kinh doanh"}
    ));
    private final JCheckBox chkLowStock = new JCheckBox("Sắp hết hàng");

    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{"Ảnh", "SKU", "Mẫu giày", "Thương hiệu", "Loại", "Màu", "Size", "Giá vốn", "Giá bán", "Tồn", "Trạng thái"}, 0
    ) {
        @Override public boolean isCellEditable(int r, int c) { return false; }

        @Override
        public Class<?> getColumnClass(int columnIndex) {
            return columnIndex == 0 ? Icon.class : Object.class;
        }
    };
    private final JTable table = new JTable(model);
    private final PaginationBar paginationBar = new PaginationBar(15, this::searchVariants);
    private List<ProductVariant> displayedVariants = List.of();
    private List<Brand> brands = List.of();
    private List<Category> categories = List.of();
    private boolean suppressFilterEvents = false;

    public CatalogPanel(AppContext context) {
        this.context = context;
        UiUtils.applyCanvasBackground(this);
        setLayout(new MigLayout("insets 16, gap 14, fill", "[grow]", "[][grow]"));
        initUi();
    }

    private void initUi() {
        SessionContext sc = context.getSessionContext();
        boolean canCreate = sc.hasPermission(AppModule.CATALOG, PermissionAction.CREATE);
        boolean canUpdate = sc.hasPermission(AppModule.CATALOG, PermissionAction.UPDATE);
        boolean canDelete = sc.hasPermission(AppModule.CATALOG, PermissionAction.DELETE);

        // 1. Floating White Action Toolbar
        JPanel toolbar = UiUtils.createToolbarCard();

        JPanel leftActions = new JPanel(new MigLayout("insets 0, gap 2", "[][][][][][][][]"));
        leftActions.setOpaque(false);

        JButton btnNewProduct = UiUtils.toolbarActionButton("Thêm", "act-add");
        btnNewProduct.setEnabled(canCreate);
        btnNewProduct.setToolTipText("Thêm mẫu giày mới & tải ảnh sản phẩm");
        btnNewProduct.addActionListener(e -> openNewProductDialog());

        JButton btnEditVariant = UiUtils.toolbarActionButton("Sửa", "act-edit");
        btnEditVariant.setEnabled(canUpdate);
        btnEditVariant.setToolTipText("Cập nhật ảnh sản phẩm, thông tin mẫu giày & giá SKU");
        btnEditVariant.addActionListener(e -> openEditVariantDialog());

        JButton btnDeleteVariant = UiUtils.toolbarActionButton("Xóa", "act-delete");
        btnDeleteVariant.setEnabled(canDelete);
        btnDeleteVariant.setToolTipText("Xóa hoặc ngừng kinh doanh biến thể SKU đang chọn");
        btnDeleteVariant.addActionListener(e -> deleteSelectedVariant());

        JButton btnBulkGen = UiUtils.toolbarActionButton("Sinh SKU", "act-matrix");
        btnBulkGen.setEnabled(canCreate);
        btnBulkGen.setToolTipText("Sinh biến thể Size × Màu hàng loạt");
        btnBulkGen.addActionListener(e -> openBulkVariantDialog());

        JButton btnBrandCat = UiUtils.toolbarActionButton("Danh mục", "act-brand");
        btnBrandCat.setEnabled(canCreate);
        btnBrandCat.setToolTipText("Thêm thương hiệu hoặc loại giày");
        btnBrandCat.addActionListener(e -> addBrandOrCategory());

        JButton btnPrintBarcode = UiUtils.toolbarActionButton("In tem", "act-barcode");
        btnPrintBarcode.setToolTipText("In tem mã vạch Code128 PDF dán hộp giày");
        btnPrintBarcode.addActionListener(e -> printSelectedBarcodeLabel());

        JButton btnImportExcel = UiUtils.toolbarActionButton("Nhập Excel", "act-excel-import");
        btnImportExcel.setEnabled(canCreate);
        btnImportExcel.addActionListener(e -> importFromExcel());

        JButton btnExportExcel = UiUtils.toolbarActionButton("Xuất Excel", "act-excel-export");
        btnExportExcel.addActionListener(e -> exportToExcel());

        leftActions.add(btnNewProduct);
        leftActions.add(btnEditVariant);
        leftActions.add(btnDeleteVariant);
        leftActions.add(btnBulkGen);
        leftActions.add(btnBrandCat);
        leftActions.add(btnPrintBarcode);
        leftActions.add(btnImportExcel);
        leftActions.add(btnExportExcel);

        JPanel rightSearch = new JPanel(new MigLayout("insets 0, gap 8, fillx", "[grow][]", "[]"));
        rightSearch.setOpaque(false);
        txtKeyword.addActionListener(e -> { paginationBar.resetToFirstPage(); searchVariants(); });
        JButton btnReset = UiUtils.refreshButton();
        btnReset.addActionListener(e -> {
            suppressFilterEvents = true;
            txtKeyword.setText("");
            if (cboBrandFilter.getItemCount() > 0) cboBrandFilter.setSelectedIndex(0);
            if (cboCategoryFilter.getItemCount() > 0) cboCategoryFilter.setSelectedIndex(0);
            cboSizeFilter.setSelectedIndex(0);
            cboStatusFilter.setSelectedIndex(0);
            chkLowStock.setSelected(false);
            suppressFilterEvents = false;
            paginationBar.resetToFirstPage();
            refreshData();
        });
        rightSearch.add(txtKeyword, "w 170:220:, growx, h 38!");
        rightSearch.add(btnReset, "h 38!");

        toolbar.add(leftActions);
        toolbar.add(new JLabel(), "growx");
        toolbar.add(rightSearch, "growx");
        add(toolbar, "growx, wrap");

        // 2. White Rounded Table Card with crisp thumbnail column & dropdown filter bar
        UiUtils.styleTable(table);
        table.setRowHeight(54);
        table.getColumnModel().getColumn(0).setPreferredWidth(64);
        table.getColumnModel().getColumn(0).setMaxWidth(72);
        table.getColumnModel().getColumn(1).setPreferredWidth(155);
        table.getColumnModel().getColumn(2).setPreferredWidth(190);
        if (canUpdate) {
            UiUtils.onDoubleClick(table, this::openEditVariantDialog);
        }
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Color.WHITE);

        JPanel filterStrip = new JPanel(new MigLayout("insets 10 16 10 16, gap 10, fillx", "[][][][][][][grow][]"));
        filterStrip.setOpaque(false);
        filterStrip.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, ThemeManager.BORDER_LIGHT));

        JLabel lblFilterTitle = new JLabel("Biến thể giày (SKU)");
        lblFilterTitle.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lblFilterTitle.setForeground(ThemeManager.BRAND_TEXT_NAVY);

        cboBrandFilter.addActionListener(e -> { if (!suppressFilterEvents) { paginationBar.resetToFirstPage(); searchVariants(); } });
        cboCategoryFilter.addActionListener(e -> { if (!suppressFilterEvents) { paginationBar.resetToFirstPage(); searchVariants(); } });
        cboSizeFilter.addActionListener(e -> { if (!suppressFilterEvents) { paginationBar.resetToFirstPage(); searchVariants(); } });
        cboStatusFilter.addActionListener(e -> { if (!suppressFilterEvents) { paginationBar.resetToFirstPage(); searchVariants(); } });
        chkLowStock.setOpaque(false);
        chkLowStock.addActionListener(e -> { paginationBar.resetToFirstPage(); searchVariants(); });

        JButton btnFilterApply = UiUtils.primaryButton("Tìm", "act-search");
        btnFilterApply.addActionListener(e -> { paginationBar.resetToFirstPage(); searchVariants(); });

        filterStrip.add(lblFilterTitle, "gapright 6");
        filterStrip.add(cboBrandFilter, "w 155!, h 36!");
        filterStrip.add(cboCategoryFilter, "w 150!, h 36!");
        filterStrip.add(cboSizeFilter, "w 115!, h 36!");
        filterStrip.add(cboStatusFilter, "w 150!, h 36!");
        filterStrip.add(chkLowStock);
        filterStrip.add(new JLabel(), "growx");
        filterStrip.add(btnFilterApply, "h 36!");

        JPanel tableCard = UiUtils.createCard(new BorderLayout());
        tableCard.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
        tableCard.add(filterStrip, BorderLayout.NORTH);
        tableCard.add(scroll, BorderLayout.CENTER);
        tableCard.add(paginationBar, BorderLayout.SOUTH);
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

            suppressFilterEvents = true;
            Object prevBrand = cboBrandFilter.getSelectedItem();
            cboBrandFilter.removeAllItems();
            cboBrandFilter.addItem("Tất cả thương hiệu");
            bList.forEach(cboBrandFilter::addItem);
            if (prevBrand instanceof Brand pb) {
                bList.stream().filter(b -> b.id() == pb.id()).findFirst().ifPresent(cboBrandFilter::setSelectedItem);
            }

            Object prevCat = cboCategoryFilter.getSelectedItem();
            cboCategoryFilter.removeAllItems();
            cboCategoryFilter.addItem("Tất cả loại giày");
            cList.forEach(cboCategoryFilter::addItem);
            if (prevCat instanceof Category pc) {
                cList.stream().filter(c -> c.id() == pc.id()).findFirst().ifPresent(cboCategoryFilter::setSelectedItem);
            }
            suppressFilterEvents = false;

            searchVariants();
        });
    }

    private void searchVariants() {
        String kw = txtKeyword.getText();
        Long brandId = cboBrandFilter.getSelectedItem() instanceof Brand b ? b.id() : null;
        Long catId = cboCategoryFilter.getSelectedItem() instanceof Category c ? c.id() : null;
        Integer size = cboSizeFilter.getSelectedItem() instanceof Integer s ? s : null;
        boolean lowOnly = chkLowStock.isSelected();
        int statusMode = cboStatusFilter.getSelectedIndex();
        boolean activeOnlyQuery = (statusMode == 0);
        int reqPage = paginationBar.getCurrentPage();
        int reqSize = paginationBar.getPageSize();

        AsyncTask.run(this, () -> {
            VariantFilter f = new VariantFilter(kw, null, brandId, catId, null, size, null, null, lowOnly, false, activeOnlyQuery);
            if (statusMode == 2) {
                List<ProductVariant> inactive = context.getCatalogService().searchVariants(f, 0, 5000).items()
                        .stream().filter(v -> !v.active()).toList();
                return new Object[]{inactive, -1L};
            }
            PageResult<ProductVariant> pageRes = context.getCatalogService().searchVariants(f, reqPage, reqSize);
            return new Object[]{pageRes.items(), pageRes.totalElements()};
        }, res -> {
            @SuppressWarnings("unchecked")
            List<ProductVariant> items = (List<ProductVariant>) res[0];
            long total = (Long) res[1];
            if (total < 0) {
                displayedVariants = paginationBar.sliceList(items);
            } else {
                displayedVariants = items;
                paginationBar.update(reqPage, total);
            }
            model.setRowCount(0);
            for (ProductVariant v : displayedVariants) {
                Icon thumb = ProductImageStorage.loadThumbnail(v.productImagePath(), 44, 44);
                model.addRow(new Object[]{
                        thumb, v.sku(), v.productName(), v.brandName(), v.categoryName(),
                        v.color(), v.size(),
                        UiUtils.formatVnd(v.costPrice()),
                        UiUtils.formatVnd(v.sellingPrice()),
                        v.stockQuantity(),
                        v.active() ? "Đang bán" : "Ngừng bán"
                });
            }
        });
    }

    private void deleteSelectedVariant() {
        int row = table.getSelectedRow();
        if (row < 0 || row >= displayedVariants.size()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 biến thể giày để xóa.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        ProductVariant v = displayedVariants.get(row);
        int confirm = JOptionPane.showConfirmDialog(
                this,
                "Bạn có chắc muốn xóa biến thể SKU '" + v.sku() + "' (" + v.productName() + " - " + v.color() + " / Size " + v.size() + ")?\n"
                        + "(Nếu biến thể đã phát sinh hóa đơn/phiếu nhập, hệ thống sẽ tự chuyển sang trạng thái Ngừng bán để bảo toàn lịch sử.)",
                "Xác nhận xóa biến thể",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        );
        if (confirm != JOptionPane.YES_OPTION) return;

        AsyncTask.run(this, () -> context.getCatalogService().deleteVariant(v.id()), hardDeleted -> {
            String msg = hardDeleted
                    ? "Đã xóa vĩnh viễn biến thể SKU '" + v.sku() + "'."
                    : "Biến thể '" + v.sku() + "' đã có lịch sử giao dịch nên đã được chuyển sang Ngừng kinh doanh.";
            JOptionPane.showMessageDialog(this, msg, "Thành công", JOptionPane.INFORMATION_MESSAGE);
            searchVariants();
        });
    }

    /**
     * Reusable left-side Image Picker block (matching modern desktop inventory dialogs).
     */
    private static final class ImagePickerBox {
        final JPanel panel;
        private final JLabel lblPreview;
        private Path selectedLocalFile;
        private String currentImagePath;
        private boolean cleared;

        ImagePickerBox(String initialImagePath, java.awt.Component parent) {
            this.currentImagePath = initialImagePath;
            this.panel = new JPanel(new MigLayout("insets 0, gap 8, wrap 1, align center", "[204!, center]"));
            this.panel.setOpaque(false);

            JLabel lblCaption = new JLabel("Hình minh họa");
            lblCaption.setFont(new Font("Segoe UI", Font.BOLD, 12));
            lblCaption.setForeground(ThemeManager.TEXT_SECONDARY);

            lblPreview = new JLabel(ProductImageStorage.loadThumbnail(initialImagePath, 190, 190), SwingConstants.CENTER);
            lblPreview.setPreferredSize(new Dimension(198, 198));
            lblPreview.setOpaque(true);
            lblPreview.setBackground(Color.WHITE);
            lblPreview.setBorder(BorderFactory.createLineBorder(ThemeManager.BORDER_LIGHT, 1, true));

            JButton btnChoose = UiUtils.outlineButton("Chọn hình ảnh", "act-add");
            btnChoose.addActionListener(e -> {
                Path picked = ProductImageStorage.chooseImageFile(parent);
                if (picked != null) {
                    selectedLocalFile = picked;
                    cleared = false;
                    lblPreview.setIcon(ProductImageStorage.loadThumbnail(picked.toString(), 190, 190));
                }
            });

            JButton btnClear = UiUtils.outlineButton("Xóa ảnh", "act-delete");
            btnClear.addActionListener(e -> {
                selectedLocalFile = null;
                currentImagePath = null;
                cleared = true;
                lblPreview.setIcon(ProductImageStorage.loadThumbnail(null, 190, 190));
            });

            panel.add(lblCaption);
            panel.add(lblPreview, "w 198!, h 198!");
            panel.add(btnChoose, "growx, h 36!");
            panel.add(btnClear, "growx, h 34!");
        }

        String resolvePathToSave(String productCode) {
            if (selectedLocalFile != null) {
                return ProductImageStorage.saveProductImage(selectedLocalFile, productCode);
            }
            return cleared ? null : currentImagePath;
        }
    }

    private void openNewProductDialog() {
        JTextField txtCode = new JTextField();
        txtCode.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Để trống để tự sinh (VD: SP036)");
        JTextField txtName = new JTextField();
        txtName.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "VD: Nike Air Force 1 '07");
        JComboBox<Brand> cboBrand = UiUtils.styleFilterCombo(new JComboBox<>(brands.toArray(Brand[]::new)));
        JComboBox<Category> cboCat = UiUtils.styleFilterCombo(new JComboBox<>(categories.toArray(Category[]::new)));
        JTextField txtMaterial = new JTextField();
        txtMaterial.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "VD: Da tổng hợp, lưới Mesh...");
        JTextField txtStyle = new JTextField();
        txtStyle.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "VD: Low-top, Running...");
        JTextField txtDesc = new JTextField();
        txtDesc.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Mô tả ngắn sản phẩm...");

        ImagePickerBox imagePicker = new ImagePickerBox(null, this);

        JPanel fields = new JPanel(new MigLayout("insets 0, gap 14 12, wrap 2, fillx", "[grow, fill][grow, fill]"));
        fields.setOpaque(false);
        fields.add(StyledDialog.fieldGroup("Mã sản phẩm", txtCode));
        fields.add(StyledDialog.fieldGroup("Tên mẫu giày *", txtName));
        fields.add(StyledDialog.fieldGroup("Thương hiệu *", cboBrand));
        fields.add(StyledDialog.fieldGroup("Loại giày *", cboCat));
        fields.add(StyledDialog.fieldGroup("Chất liệu", txtMaterial));
        fields.add(StyledDialog.fieldGroup("Kiểu dáng", txtStyle));
        fields.add(StyledDialog.fieldGroup("Mô tả", txtDesc), "span 2");

        JPanel rootForm = new JPanel(new MigLayout("insets 0, gap 22, fillx", "[204!][grow, fill]", "[top]"));
        rootForm.setOpaque(false);
        rootForm.add(imagePicker.panel, "aligny top");
        rootForm.add(fields, "growx");

        if (!StyledDialog.showConfirmForm(this, "Thêm sản phẩm mới", rootForm, "Tạo mẫu giày", "Huỷ bỏ", 820)) {
            return;
        }
        Brand b = (Brand) cboBrand.getSelectedItem();
        Category c = (Category) cboCat.getSelectedItem();
        if (b == null || c == null) return;

        AsyncTask.run(this, () -> {
            String savedImagePath = imagePicker.resolvePathToSave(txtCode.getText());
            return context.getCatalogService().createProduct(
                    txtCode.getText(), txtName.getText(), b.id(), c.id(),
                    txtMaterial.getText(), txtStyle.getText(), txtDesc.getText(), savedImagePath
            );
        }, created -> {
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
            JComboBox<String> cboProd = UiUtils.styleFilterCombo(new JComboBox<>(
                    products.stream().map(p -> p.code() + " — " + p.name()).toArray(String[]::new)
            ));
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

        AsyncTask.run(this, () -> context.getCatalogService().getProduct(v.productId()), product -> {
            ImagePickerBox imagePicker = new ImagePickerBox(product.imagePath(), this);

            JTextField txtSku = new JTextField(v.sku() + " (" + v.color() + " / Size " + v.size() + ")");
            txtSku.setEditable(false);
            JTextField txtName = new JTextField(product.name());
            JComboBox<Brand> cboBrand = UiUtils.styleFilterCombo(new JComboBox<>(brands.toArray(Brand[]::new)));
            brands.stream().filter(b -> b.id() == product.brandId()).findFirst().ifPresent(cboBrand::setSelectedItem);
            JComboBox<Category> cboCat = UiUtils.styleFilterCombo(new JComboBox<>(categories.toArray(Category[]::new)));
            categories.stream().filter(c -> c.id() == product.categoryId()).findFirst().ifPresent(cboCat::setSelectedItem);
            JTextField txtMaterial = new JTextField(product.material() != null ? product.material() : "");
            JTextField txtStyle = new JTextField(product.style() != null ? product.style() : "");

            JTextField txtCost = new JTextField(v.costPrice().toBigInteger().toString());
            JTextField txtSell = new JTextField(v.sellingPrice().toBigInteger().toString());
            JSpinner spMin = new JSpinner(new SpinnerNumberModel(v.minStockThreshold(), 0, 500, 1));
            JCheckBox chkActive = new JCheckBox("Đang kinh doanh", v.active());
            chkActive.setOpaque(false);

            JPanel fields = new JPanel(new MigLayout("insets 0, gap 14 12, wrap 2, fillx", "[grow, fill][grow, fill]"));
            fields.setOpaque(false);
            fields.add(StyledDialog.fieldGroup("Biến thể SKU", txtSku));
            fields.add(StyledDialog.fieldGroup("Tên mẫu giày *", txtName));
            fields.add(StyledDialog.fieldGroup("Thương hiệu *", cboBrand));
            fields.add(StyledDialog.fieldGroup("Loại giày *", cboCat));
            fields.add(StyledDialog.fieldGroup("Chất liệu", txtMaterial));
            fields.add(StyledDialog.fieldGroup("Kiểu dáng", txtStyle));
            fields.add(StyledDialog.fieldGroup("Giá vốn SKU (VNĐ) *", txtCost));
            fields.add(StyledDialog.fieldGroup("Giá bán SKU (VNĐ) *", txtSell));
            fields.add(StyledDialog.fieldGroup("Ngưỡng cảnh báo tồn", spMin));
            fields.add(StyledDialog.fieldGroup("Trạng thái SKU", chkActive));

            JPanel rootForm = new JPanel(new MigLayout("insets 0, gap 22, fillx", "[204!][grow, fill]", "[top]"));
            rootForm.setOpaque(false);
            rootForm.add(imagePicker.panel, "aligny top");
            rootForm.add(fields, "growx");

            if (!StyledDialog.showConfirmForm(this, "Cập nhật sản phẩm & cấu hình SKU", rootForm, "Lưu thay đổi", "Huỷ bỏ", 840)) {
                return;
            }
            try {
                Brand b = (Brand) cboBrand.getSelectedItem();
                Category c = (Category) cboCat.getSelectedItem();
                BigDecimal cost = UiUtils.parseMoneyField(txtCost.getText(), "Giá vốn");
                BigDecimal sell = UiUtils.parseMoneyField(txtSell.getText(), "Giá bán");
                int min = (Integer) spMin.getValue();

                AsyncTask.runVoid(this, () -> {
                    String savedImagePath = imagePicker.resolvePathToSave(product.code());
                    context.getCatalogService().updateProduct(
                            product.id(), txtName.getText(), b.id(), c.id(),
                            txtMaterial.getText(), txtStyle.getText(), product.description(), savedImagePath, product.active()
                    );
                    context.getCatalogService().updateVariantDetails(
                            v.id(), cost, sell, min, chkActive.isSelected()
                    );
                }, () -> {
                    JOptionPane.showMessageDialog(this, "Cập nhật ảnh sản phẩm và cấu hình SKU " + v.sku() + " thành công!", "Thành công", JOptionPane.INFORMATION_MESSAGE);
                    searchVariants();
                });
            } catch (Exception ex) {
                AsyncTask.handleError(this, ex);
            }
        });
    }

    private void addBrandOrCategory() {
        JComboBox<String> cboType = UiUtils.styleFilterCombo(new JComboBox<>(new String[]{"Thương hiệu mới", "Loại giày mới"}));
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
