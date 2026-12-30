package com.loopy.shoestore.ui.pos;

import com.formdev.flatlaf.FlatClientProperties;
import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.CreateOrderRequest;
import com.loopy.shoestore.domain.Customer;
import com.loopy.shoestore.domain.Order;
import com.loopy.shoestore.domain.OrderLineInput;
import com.loopy.shoestore.domain.PaymentMethod;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.domain.ProductVariant;
import com.loopy.shoestore.domain.VariantFilter;
import com.loopy.shoestore.service.PromotionService;
import com.loopy.shoestore.ui.common.AsyncTask;
import com.loopy.shoestore.ui.common.PaginationBar;
import com.loopy.shoestore.ui.common.ProductImageStorage;
import com.loopy.shoestore.ui.common.UiUtils;
import com.loopy.shoestore.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import java.awt.Color;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Clean White-Card POS Checkout Screen:
 * - Instant Barcode/SKU scanner entry (F2)
 * - Hold / Park Cart (F4) & Resume Held Cart (F6)
 * - Live product & voucher discount preview, cash change calculator, offline VietQR dialog
 * - F9 Checkout & immediate PDF invoice export
 */
public class PosPanel extends JPanel {

    private static final DateTimeFormatter HOLD_TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private record CartEntry(ProductVariant variant, int quantity, BigDecimal unitDiscount) {
        BigDecimal lineGross() {
            return variant.sellingPrice().multiply(BigDecimal.valueOf(quantity));
        }

        BigDecimal lineDiscount() {
            return unitDiscount.multiply(BigDecimal.valueOf(quantity));
        }

        BigDecimal lineTotal() {
            return lineGross().subtract(lineDiscount());
        }
    }

    private record HeldCart(String label, Map<Long, CartEntry> items, String voucherCode, String note) {
    }

    private record CustomerChoice(Long id, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private final AppContext context;

    private final JTextField txtBarcode = new JTextField();
    private final JTextField txtSearch = UiUtils.searchField("Tìm theo tên giày, hãng, SKU...");
    private final DefaultTableModel catalogModel = new DefaultTableModel(
            new Object[]{"SKU", "Sản phẩm", "Hãng", "Màu", "Size", "Giá bán", "Tồn"}, 0
    ) {
        @Override public boolean isCellEditable(int row, int col) { return false; }
    };
    private final JTable tblCatalog = new JTable(catalogModel);
    private final PaginationBar catalogPagination = new PaginationBar(15, this::loadCatalog, true);
    private final JLabel lblPreviewImg = new JLabel(ProductImageStorage.loadThumbnail(null, 58, 58));
    private final JLabel lblPreviewTitle = new JLabel("Chọn 1 mẫu giày để xem ảnh & thêm vào giỏ");
    private final JLabel lblPreviewMeta = new JLabel("Nhấp đúp vào dòng sản phẩm hoặc nhấn F2 để quét mã vạch");
    private List<ProductVariant> displayedVariants = List.of();

    private final DefaultTableModel cartModel = new DefaultTableModel(
            new Object[]{"SKU", "Sản phẩm", "Màu/Size", "SL", "Đơn giá", "Giảm", "Thành tiền"}, 0
    ) {
        @Override public boolean isCellEditable(int row, int col) { return false; }
    };
    private final JTable tblCart = new JTable(cartModel);
    private final Map<Long, CartEntry> cart = new LinkedHashMap<>();
    private final List<HeldCart> heldCarts = new ArrayList<>();

    private final JButton btnHoldCart = UiUtils.outlineButton("Treo đơn (F4)", "act-hold");
    private final JButton btnResumeCart = UiUtils.outlineButton("Đơn treo (0) [F6]", "act-resume");
    private final JComboBox<CustomerChoice> cboCustomer = new JComboBox<>();
    private final JTextField txtVoucher = new JTextField();
    private final JComboBox<PaymentMethod> cboPayment = new JComboBox<>(PaymentMethod.values());
    private final JTextField txtCashReceived = new JTextField();
    private final JTextField txtNote = new JTextField();

    private final JLabel lblSubtotal = new JLabel("0đ");
    private final JLabel lblDiscount = new JLabel("0đ");
    private final JLabel lblTotal = new JLabel("0đ");
    private final JLabel lblChange = new JLabel("0đ");
    private final JButton btnCheckout = UiUtils.primaryButton("Thanh toán (F9)", "act-check");

    private BigDecimal appliedVoucherDiscount = BigDecimal.ZERO;
    private String appliedVoucherCode = null;
    private BigDecimal currentTotal = BigDecimal.ZERO;

    public PosPanel(AppContext context) {
        this.context = context;
        UiUtils.applyCanvasBackground(this);
        setLayout(new MigLayout("insets 16, gap 12, fill", "[55%, grow, fill][45%, grow, fill]", "[grow]"));
        initUi();
        bindShortcuts();
    }

    private void initUi() {
        // --- LEFT WHITE CARD: Barcode + Product Catalog ---
        JPanel leftCard = UiUtils.createCard(new MigLayout("insets 14 16 14 16, gap 10, fill", "[grow]", "[][][][grow][][][]"));

        JPanel leftHeader = new JPanel(new MigLayout("insets 0, fillx", "[grow][]"));
        leftHeader.setOpaque(false);
        JLabel lblLeftTitle = new JLabel("CHỌN SẢN PHẨM / QUÉT MÃ VẠCH (F2)");
        lblLeftTitle.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lblLeftTitle.setForeground(ThemeManager.BRAND_TEXT_NAVY);
        JButton btnRefresh = UiUtils.refreshButton();
        btnRefresh.addActionListener(e -> {
            txtSearch.setText("");
            catalogPagination.resetToFirstPage();
            loadCatalog();
        });
        leftHeader.add(lblLeftTitle, "growx");
        leftHeader.add(btnRefresh, "h 34!");
        leftCard.add(leftHeader, "growx, wrap");

        // Barcode input row
        JPanel barcodeRow = new JPanel(new MigLayout("insets 0, gap 8, fillx", "[grow][]"));
        barcodeRow.setOpaque(false);
        txtBarcode.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Quét mã vạch hoặc nhập mã SKU rồi nhấn Enter...");
        txtBarcode.putClientProperty(FlatClientProperties.TEXT_FIELD_LEADING_ICON, UiUtils.svgIcon("act-barcode", 18));
        txtBarcode.putClientProperty(FlatClientProperties.STYLE, "arc: 10; margin: 0,8,0,8");
        txtBarcode.addActionListener(e -> addByBarcodeOrSku());
        JButton btnScanAdd = UiUtils.primaryButton("Thêm SKU", "act-add");
        btnScanAdd.addActionListener(e -> addByBarcodeOrSku());
        barcodeRow.add(txtBarcode, "growx, h 38!");
        barcodeRow.add(btnScanAdd, "h 38!");
        leftCard.add(barcodeRow, "growx, wrap");

        // Catalog keyword filter
        txtSearch.addActionListener(e -> { catalogPagination.resetToFirstPage(); loadCatalog(); });
        leftCard.add(txtSearch, "growx, h 38!, wrap");

        UiUtils.styleTable(tblCatalog);
        tblCatalog.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) updateSelectedPreview();
        });
        tblCatalog.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    addSelectedCatalogVariant();
                }
            }
        });
        JScrollPane catalogScroll = new JScrollPane(tblCatalog);
        catalogScroll.setBorder(BorderFactory.createLineBorder(ThemeManager.BORDER_LIGHT, 1, true));
        catalogScroll.getViewport().setBackground(Color.WHITE);
        leftCard.add(catalogScroll, "grow, wrap");
        leftCard.add(catalogPagination, "growx, wrap");

        // Selected product image preview strip
        JPanel previewStrip = new JPanel(new MigLayout("insets 8 12 8 12, gap 12 2, fillx", "[60!][grow]", "[]2[]"));
        previewStrip.setBackground(ThemeManager.CANVAS_BG);
        previewStrip.setBorder(BorderFactory.createLineBorder(ThemeManager.BORDER_LIGHT, 1, true));
        lblPreviewTitle.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lblPreviewTitle.setForeground(ThemeManager.TEXT_PRIMARY);
        lblPreviewMeta.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblPreviewMeta.setForeground(ThemeManager.TEXT_SECONDARY);
        previewStrip.add(lblPreviewImg, "spany 2, aligny center");
        previewStrip.add(lblPreviewTitle, "growx, wmin 0, wrap");
        previewStrip.add(lblPreviewMeta, "growx, wmin 0");
        leftCard.add(previewStrip, "growx, wmin 0, wrap");

        JButton btnAddSelected = UiUtils.primaryButton("Thêm sản phẩm đang chọn vào giỏ hàng", "act-add");
        btnAddSelected.addActionListener(e -> addSelectedCatalogVariant());
        leftCard.add(btnAddSelected, "growx, h 40!");

        // --- RIGHT WHITE CARD: Cart + Payment ---
        JPanel rightCard = UiUtils.createCard(new MigLayout("insets 14 16 14 16, gap 10, fill", "[grow]", "[][][grow][][]"));

        // Header + Hold/Resume buttons
        JPanel rightHeader = new JPanel(new MigLayout("insets 0, gap 8, fillx", "[grow][][]"));
        rightHeader.setOpaque(false);
        JLabel lblRightTitle = new JLabel("GIỎ HÀNG POS & THANH TOÁN");
        lblRightTitle.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lblRightTitle.setForeground(ThemeManager.BRAND_TEXT_NAVY);
        btnHoldCart.addActionListener(e -> holdCurrentCart());
        btnResumeCart.addActionListener(e -> resumeHeldCart());
        rightHeader.add(lblRightTitle, "growx, wmin 0");
        rightHeader.add(btnHoldCart, "h 34!");
        rightHeader.add(btnResumeCart, "h 34!");
        rightCard.add(rightHeader, "growx, wmin 0, wrap");

        // Line quantity actions
        JPanel qtyBar = new JPanel(new MigLayout("insets 0, gap 6, fillx", "[][][][grow]"));
        qtyBar.setOpaque(false);
        JButton btnPlus = UiUtils.outlineButton("+1 SL", null);
        btnPlus.addActionListener(e -> adjustSelectedCartQty(1));
        JButton btnMinus = UiUtils.outlineButton("-1 SL", null);
        btnMinus.addActionListener(e -> adjustSelectedCartQty(-1));
        JButton btnRemove = UiUtils.dangerButton("Xóa dòng");
        btnRemove.addActionListener(e -> removeSelectedCartItem());
        qtyBar.add(btnPlus, "h 32!");
        qtyBar.add(btnMinus, "h 32!");
        qtyBar.add(btnRemove, "h 32!");
        rightCard.add(qtyBar, "growx, wrap");

        UiUtils.styleTable(tblCart);
        JScrollPane cartScroll = new JScrollPane(tblCart);
        cartScroll.setBorder(BorderFactory.createLineBorder(ThemeManager.BORDER_LIGHT, 1, true));
        cartScroll.getViewport().setBackground(Color.WHITE);
        rightCard.add(cartScroll, "grow, h 170::, wrap");

        // Customer / Voucher / Payment Form
        JPanel form = new JPanel(new MigLayout("insets 4 0 4 0, gap 8 8, fillx", "[112!][grow][]", "[]"));
        form.setOpaque(false);
        UiUtils.styleFilterCombo(cboCustomer);
        UiUtils.styleFilterCombo(cboPayment);
        form.add(fieldLabel("Khách hàng:"));
        form.add(cboCustomer, "span 2, growx, wmin 0, h 34!, wrap");

        form.add(fieldLabel("Mã Voucher:"));
        txtVoucher.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "VD: LOOPY50K");
        txtVoucher.putClientProperty(FlatClientProperties.STYLE, "arc: 8");
        JButton btnApplyVoucher = UiUtils.outlineButton("Áp dụng", "nav-promo");
        btnApplyVoucher.addActionListener(e -> applyVoucher());
        form.add(txtVoucher, "growx, h 34!");
        form.add(btnApplyVoucher, "h 34!, wrap");

        form.add(fieldLabel("Thanh toán:"));
        cboPayment.addActionListener(e -> toggleCashField());
        form.add(cboPayment, "span 2, growx, h 34!, wrap");

        form.add(fieldLabel("Khách đưa:"));
        txtCashReceived.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Nhập tiền mặt khách đưa...");
        txtCashReceived.putClientProperty(FlatClientProperties.STYLE, "arc: 8");
        txtCashReceived.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { updateChangePreview(); }
            @Override public void removeUpdate(DocumentEvent e) { updateChangePreview(); }
            @Override public void changedUpdate(DocumentEvent e) { updateChangePreview(); }
        });
        form.add(txtCashReceived, "span 2, growx, h 34!, wrap");

        form.add(fieldLabel("Ghi chú:"));
        txtNote.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Ghi chú đơn hàng (tùy chọn)");
        txtNote.putClientProperty(FlatClientProperties.STYLE, "arc: 8");
        form.add(txtNote, "span 2, growx, h 34!, wrap");
        rightCard.add(form, "growx, wrap");

        // Totals + Action Buttons
        JPanel summary = new JPanel(new MigLayout("insets 10 12 4 12, gap 6, fillx", "[grow][right]", "[]"));
        summary.setBackground(ThemeManager.CANVAS_BG);
        summary.setBorder(BorderFactory.createLineBorder(ThemeManager.BORDER_LIGHT, 1, true));

        lblSubtotal.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        lblDiscount.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        lblTotal.setFont(new Font("Segoe UI", Font.BOLD, 21));
        lblTotal.setForeground(ThemeManager.BRAND_PRIMARY);
        lblChange.setFont(new Font("Segoe UI", Font.BOLD, 14));
        lblChange.setForeground(ThemeManager.SUCCESS_GREEN);

        summary.add(fieldLabel("Tạm tính:"));
        summary.add(lblSubtotal, "wrap");
        summary.add(fieldLabel("Tổng giảm giá (SP + Voucher):"));
        summary.add(lblDiscount, "wrap");
        JLabel lblTotalCap = new JLabel("TỔNG THANH TOÁN:");
        lblTotalCap.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lblTotalCap.setForeground(ThemeManager.BRAND_TEXT_NAVY);
        summary.add(lblTotalCap);
        summary.add(lblTotal, "wrap");
        summary.add(fieldLabel("Tiền thối lại:"));
        summary.add(lblChange, "wrap");

        JPanel btnBar = new JPanel(new MigLayout("insets 8 0 6 0, gap 10, fillx", "[36%][64%]"));
        btnBar.setOpaque(false);
        JButton btnClear = UiUtils.outlineButton("Làm mới (ESC)", "act-refresh");
        btnClear.addActionListener(e -> clearCart());
        btnCheckout.setFont(new Font("Segoe UI", Font.BOLD, 14));
        btnCheckout.setEnabled(context.getSessionContext().hasPermission(AppModule.POS, PermissionAction.CREATE));
        btnCheckout.addActionListener(e -> checkout());
        btnBar.add(btnClear, "growx, h 42!");
        btnBar.add(btnCheckout, "growx, h 42!");
        summary.add(btnBar, "span 2, growx");

        rightCard.add(summary, "growx");

        add(leftCard, "grow, wmin 0");
        add(rightCard, "grow, wmin 0");
    }

    private static JLabel fieldLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(new Font("Segoe UI", Font.BOLD, 12));
        l.setForeground(ThemeManager.TEXT_SECONDARY);
        return l;
    }

    private void bindShortcuts() {
        registerKey("focusBarcode", KeyStroke.getKeyStroke(KeyEvent.VK_F2, 0), () -> txtBarcode.requestFocusInWindow());
        registerKey("holdCart", KeyStroke.getKeyStroke(KeyEvent.VK_F4, 0), this::holdCurrentCart);
        registerKey("resumeCart", KeyStroke.getKeyStroke(KeyEvent.VK_F6, 0), this::resumeHeldCart);
        registerKey("checkout", KeyStroke.getKeyStroke(KeyEvent.VK_F9, 0), this::checkout);
        registerKey("clearCart", KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), this::clearCart);
    }

    private void registerKey(String name, KeyStroke ks, Runnable action) {
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(ks, name);
        getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                action.run();
            }
        });
    }

    public void refreshData() {
        loadCatalog();
        loadCustomers();
    }

    private void loadCatalog() {
        String kw = txtSearch.getText();
        int page = catalogPagination.getCurrentPage();
        int size = catalogPagination.getPageSize();
        AsyncTask.run(this, () -> {
            VariantFilter filter = new VariantFilter(kw, null, null, null, null, null, null, null, false, true, true);
            return context.getCatalogService().searchVariants(filter, page, size);
        }, (PageResult<ProductVariant> pageRes) -> {
            displayedVariants = pageRes.items();
            catalogPagination.update(pageRes.page(), pageRes.totalElements());
            catalogModel.setRowCount(0);
            for (ProductVariant v : displayedVariants) {
                catalogModel.addRow(new Object[]{
                        v.sku(), v.productName(), v.brandName(), v.color(), v.size(),
                        UiUtils.formatVnd(v.sellingPrice()), v.stockQuantity()
                });
            }
            updateSelectedPreview();
        });
    }

    private void updateSelectedPreview() {
        int row = tblCatalog.getSelectedRow();
        if (row < 0 || row >= displayedVariants.size()) {
            lblPreviewImg.setIcon(ProductImageStorage.loadThumbnail(null, 58, 58));
            lblPreviewTitle.setText("Chọn 1 mẫu giày để xem ảnh & thêm vào giỏ");
            lblPreviewMeta.setText("Nhấp đúp vào dòng sản phẩm hoặc nhấn F2 để quét mã vạch");
            return;
        }
        ProductVariant v = displayedVariants.get(row);
        lblPreviewImg.setIcon(ProductImageStorage.loadThumbnail(v.productImagePath(), 58, 58));
        lblPreviewTitle.setText(v.productName() + "  (" + v.brandName() + ")");
        lblPreviewMeta.setText(
                v.sku() + "  •  Màu " + v.color() + " / Size " + v.size()
                        + "  •  Giá: " + UiUtils.formatVnd(v.sellingPrice())
                        + "  •  Tồn: " + v.stockQuantity()
        );
    }

    private void loadCustomers() {
        AsyncTask.run(this, () -> context.getCustomerService().searchCustomers(null, null, true, 0, 200).items(), list -> {
            cboCustomer.removeAllItems();
            cboCustomer.addItem(new CustomerChoice(null, "Khách lẻ (Không tích điểm)"));
            for (Customer c : list) {
                cboCustomer.addItem(new CustomerChoice(c.id(), c.code() + " — " + c.fullName() + " (" + c.phone() + ")"));
            }
        });
    }

    private void addByBarcodeOrSku() {
        String code = txtBarcode.getText().trim();
        if (code.isEmpty()) {
            return;
        }
        AsyncTask.run(this, () -> {
            ProductVariant v = context.getCatalogService().findVariantBySkuOrBarcode(code);
            BigDecimal discount = context.getPromotionService()
                    .findBestProductDiscountPerUnit(v.productId(), v.sellingPrice(), LocalDateTime.now());
            return new Object[]{v, discount};
        }, res -> {
            txtBarcode.setText("");
            addVariantToCart((ProductVariant) res[0], (BigDecimal) res[1]);
        });
    }

    private void addSelectedCatalogVariant() {
        int row = tblCatalog.getSelectedRow();
        if (row < 0 || row >= displayedVariants.size()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 sản phẩm trong danh sách.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        ProductVariant v = displayedVariants.get(row);
        AsyncTask.run(this, () -> context.getPromotionService()
                        .findBestProductDiscountPerUnit(v.productId(), v.sellingPrice(), LocalDateTime.now()),
                discount -> addVariantToCart(v, discount));
    }

    private void addVariantToCart(ProductVariant variant, BigDecimal unitDiscount) {
        if (variant.stockQuantity() <= 0) {
            JOptionPane.showMessageDialog(this, "Sản phẩm '" + variant.sku() + "' hiện đã hết hàng.", "Hết hàng", JOptionPane.WARNING_MESSAGE);
            return;
        }
        CartEntry existing = cart.get(variant.id());
        int nextQty = existing == null ? 1 : existing.quantity() + 1;
        if (nextQty > variant.stockQuantity()) {
            JOptionPane.showMessageDialog(this,
                    "Số lượng vượt tồn kho khả dụng (" + variant.stockQuantity() + " đôi) của " + variant.sku(),
                    "Cảnh báo tồn kho", JOptionPane.WARNING_MESSAGE);
            return;
        }
        cart.put(variant.id(), new CartEntry(variant, nextQty, unitDiscount));
        resetVoucherPreview();
        rebuildCartTable();
    }

    private void adjustSelectedCartQty(int delta) {
        int row = tblCart.getSelectedRow();
        if (row < 0 || row >= cart.size()) return;
        Long variantId = new ArrayList<>(cart.keySet()).get(row);
        CartEntry entry = cart.get(variantId);
        int nextQty = entry.quantity() + delta;
        if (nextQty <= 0) {
            cart.remove(variantId);
        } else if (nextQty > entry.variant().stockQuantity()) {
            JOptionPane.showMessageDialog(this, "Vượt tồn kho khả dụng (" + entry.variant().stockQuantity() + ").", "Cảnh báo", JOptionPane.WARNING_MESSAGE);
            return;
        } else {
            cart.put(variantId, new CartEntry(entry.variant(), nextQty, entry.unitDiscount()));
        }
        resetVoucherPreview();
        rebuildCartTable();
        if (row < tblCart.getRowCount()) {
            tblCart.setRowSelectionInterval(row, row);
        }
    }

    private void removeSelectedCartItem() {
        int row = tblCart.getSelectedRow();
        if (row < 0 || row >= cart.size()) return;
        Long variantId = new ArrayList<>(cart.keySet()).get(row);
        cart.remove(variantId);
        resetVoucherPreview();
        rebuildCartTable();
    }

    private void holdCurrentCart() {
        if (cart.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Giỏ hàng đang trống, không có gì để treo đơn.", "Thông báo", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        String label = "Đơn treo lúc " + LocalDateTime.now().format(HOLD_TIME_FMT)
                + " (" + cart.size() + " dòng — " + UiUtils.formatVnd(currentTotal) + ")";
        heldCarts.add(new HeldCart(label, new LinkedHashMap<>(cart), txtVoucher.getText(), txtNote.getText()));
        clearCart();
        updateHeldButtonLabel();
        JOptionPane.showMessageDialog(this, "Đã lưu tạm vào danh sách đơn treo!\nNhấn F6 để mở lại bất kỳ lúc nào.", "Đã treo đơn", JOptionPane.INFORMATION_MESSAGE);
    }

    private void resumeHeldCart() {
        if (heldCarts.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Không có đơn treo nào đang chờ.", "Thông báo", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        String[] options = heldCarts.stream().map(HeldCart::label).toArray(String[]::new);
        Object selected = JOptionPane.showInputDialog(
                this, "Chọn đơn treo muốn khôi phục lại giỏ hàng:", "Mở đơn treo (F6)",
                JOptionPane.QUESTION_MESSAGE, null, options, options[0]
        );
        if (selected == null) return;
        int idx = java.util.Arrays.asList(options).indexOf(selected.toString());
        if (idx >= 0) {
            HeldCart held = heldCarts.remove(idx);
            cart.clear();
            cart.putAll(held.items());
            txtVoucher.setText(held.voucherCode());
            txtNote.setText(held.note());
            resetVoucherPreview();
            rebuildCartTable();
            updateHeldButtonLabel();
        }
    }

    private void updateHeldButtonLabel() {
        btnResumeCart.setText("Đơn treo (" + heldCarts.size() + ") [F6]");
    }

    private void applyVoucher() {
        String code = txtVoucher.getText().trim();
        if (code.isEmpty()) {
            resetVoucherPreview();
            rebuildCartTable();
            return;
        }
        if (cart.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Vui lòng thêm sản phẩm vào giỏ trước khi áp mã.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        BigDecimal afterLineDiscounts = cart.values().stream()
                .map(CartEntry::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        AsyncTask.run(this, () -> context.getPromotionService().validateOrderVoucher(code, afterLineDiscounts, LocalDateTime.now()),
                (PromotionService.VoucherDiscount calc) -> {
                    appliedVoucherCode = calc.promotion().code();
                    appliedVoucherDiscount = calc.discountAmount();
                    rebuildCartTable();
                    JOptionPane.showMessageDialog(this,
                            "Áp dụng thành công mã " + appliedVoucherCode + " (-" + UiUtils.formatVnd(appliedVoucherDiscount) + ")",
                            "Voucher hợp lệ", JOptionPane.INFORMATION_MESSAGE);
                });
    }

    private void resetVoucherPreview() {
        appliedVoucherCode = null;
        appliedVoucherDiscount = BigDecimal.ZERO;
    }

    private void rebuildCartTable() {
        cartModel.setRowCount(0);
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal lineDiscounts = BigDecimal.ZERO;

        for (CartEntry entry : cart.values()) {
            ProductVariant v = entry.variant();
            cartModel.addRow(new Object[]{
                    v.sku(),
                    v.productName(),
                    v.color() + " / " + v.size(),
                    entry.quantity(),
                    UiUtils.formatVnd(v.sellingPrice()),
                    entry.lineDiscount().compareTo(BigDecimal.ZERO) > 0 ? "-" + UiUtils.formatVnd(entry.lineDiscount()) : "0đ",
                    UiUtils.formatVnd(entry.lineTotal())
            });
            subtotal = subtotal.add(entry.lineGross());
            lineDiscounts = lineDiscounts.add(entry.lineDiscount());
        }

        BigDecimal totalDiscount = lineDiscounts.add(appliedVoucherDiscount);
        currentTotal = subtotal.subtract(totalDiscount).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

        lblSubtotal.setText(UiUtils.formatVnd(subtotal));
        lblDiscount.setText("-" + UiUtils.formatVnd(totalDiscount));
        lblTotal.setText(UiUtils.formatVnd(currentTotal));
        updateChangePreview();
    }

    private void toggleCashField() {
        boolean isCash = cboPayment.getSelectedItem() == PaymentMethod.CASH;
        txtCashReceived.setEnabled(isCash);
        if (!isCash) {
            txtCashReceived.setText("");
            lblChange.setText("0đ");
        }
    }

    private void updateChangePreview() {
        if (cboPayment.getSelectedItem() != PaymentMethod.CASH) {
            lblChange.setText("0đ");
            return;
        }
        String raw = txtCashReceived.getText().trim().replace(".", "").replace(",", "");
        if (raw.isEmpty()) {
            lblChange.setText("0đ");
            return;
        }
        try {
            BigDecimal received = new BigDecimal(raw);
            BigDecimal change = received.subtract(currentTotal);
            if (change.compareTo(BigDecimal.ZERO) < 0) {
                lblChange.setText("Thiếu " + UiUtils.formatVnd(change.abs()));
                lblChange.setForeground(ThemeManager.DANGER_RED);
            } else {
                lblChange.setText(UiUtils.formatVnd(change));
                lblChange.setForeground(ThemeManager.SUCCESS_GREEN);
            }
        } catch (NumberFormatException ignored) {
            lblChange.setText("—");
        }
    }

    private void clearCart() {
        cart.clear();
        txtVoucher.setText("");
        txtCashReceived.setText("");
        txtNote.setText("");
        resetVoucherPreview();
        rebuildCartTable();
    }

    private void checkout() {
        if (cart.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Giỏ hàng đang trống!", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }

        PaymentMethod method = (PaymentMethod) cboPayment.getSelectedItem();
        BigDecimal cashReceived = null;
        if (method == PaymentMethod.CASH) {
            if (!txtCashReceived.getText().isBlank()) {
                cashReceived = UiUtils.parseMoneyField(txtCashReceived.getText(), "Tiền khách đưa");
                if (cashReceived.compareTo(currentTotal) < 0) {
                    JOptionPane.showMessageDialog(this, "Tiền khách đưa chưa đủ tổng thanh toán!", "Lỗi thanh toán", JOptionPane.WARNING_MESSAGE);
                    return;
                }
            } else {
                cashReceived = currentTotal;
            }
        }

        if (method == PaymentMethod.BANK_TRANSFER) {
            String ref = "LOOPY POS " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("HHmmss"));
            VietQrDialog qrDialog = new VietQrDialog(
                    SwingUtilities.getWindowAncestor(this),
                    context.getVietQrGenerator(),
                    currentTotal,
                    ref
            );
            qrDialog.setVisible(true);
            if (!qrDialog.isConfirmed()) {
                return;
            }
        }

        CustomerChoice chosenCustomer = (CustomerChoice) cboCustomer.getSelectedItem();
        Long customerId = chosenCustomer != null ? chosenCustomer.id() : null;
        String voucher = appliedVoucherCode != null ? appliedVoucherCode : txtVoucher.getText().trim();
        List<OrderLineInput> lines = cart.values().stream()
                .map(e -> new OrderLineInput(e.variant().id(), e.quantity()))
                .toList();

        CreateOrderRequest req = new CreateOrderRequest(customerId, method, cashReceived, voucher, txtNote.getText(), lines);
        btnCheckout.setEnabled(false);

        AsyncTask.run(
                this,
                () -> context.getOrderService().createOrder(req),
                (Order createdOrder) -> {
                    clearCart();
                    loadCatalog();
                    int printChoice = JOptionPane.showConfirmDialog(
                            this,
                            "Thanh toán thành công!\nMã hóa đơn: " + createdOrder.orderCode()
                                    + "\nTổng tiền: " + UiUtils.formatVnd(createdOrder.totalAmount())
                                    + "\n\nBạn có muốn xuất Hóa đơn PDF ngay bây giờ không?",
                            "Thanh toán thành công",
                            JOptionPane.YES_NO_OPTION
                    );
                    if (printChoice == JOptionPane.YES_OPTION) {
                        Path pdfPath = UiUtils.chooseSaveFile(this, createdOrder.orderCode() + ".pdf", "PDF Document (*.pdf)", "pdf");
                        if (pdfPath != null) {
                            AsyncTask.runVoid(this,
                                    () -> context.getPdfReportService().exportOrderInvoice(createdOrder, pdfPath),
                                    () -> UiUtils.openFileInDesktop(this, pdfPath));
                        }
                    }
                },
                () -> btnCheckout.setEnabled(true)
        );
    }
}
