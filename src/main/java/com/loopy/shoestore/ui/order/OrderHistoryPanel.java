package com.loopy.shoestore.ui.order;

import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.domain.Order;
import com.loopy.shoestore.domain.OrderItem;
import com.loopy.shoestore.domain.OrderStatus;
import com.loopy.shoestore.domain.ProductVariant;
import com.loopy.shoestore.domain.Role;
import com.loopy.shoestore.ui.common.AsyncTask;
import com.loopy.shoestore.ui.common.StyledDialog;
import com.loopy.shoestore.ui.common.UiUtils;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.table.DefaultTableModel;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Clean White-Card Order History viewer with Invoice PDF export, Admin Cancellation, and Shoe Size Exchange.
 */
public class OrderHistoryPanel extends JPanel {

    private final AppContext context;

    private final JTextField txtSearch = UiUtils.searchField("Tìm mã hóa đơn, khách hàng, SĐT...");
    private final JComboBox<Object> cboStatus = new JComboBox<>(new Object[]{"Tất cả trạng thái", OrderStatus.COMPLETED, OrderStatus.CANCELLED});

    private final DefaultTableModel orderModel = new DefaultTableModel(
            new Object[]{"Mã HĐ", "Ngày lập", "Khách hàng", "Thu ngân", "Thanh toán", "Tạm tính", "Giảm giá", "Tổng tiền", "Trạng thái"}, 0
    ) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable tblOrders = new JTable(orderModel);

    private final DefaultTableModel itemModel = new DefaultTableModel(
            new Object[]{"SKU", "Sản phẩm", "Màu / Size", "SL", "Đơn giá", "Giảm giá", "Thành tiền", "Lợi nhuận gộp"}, 0
    ) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable tblItems = new JTable(itemModel);

    private List<Order> displayedOrders = List.of();
    private Order selectedOrder;

    public OrderHistoryPanel(AppContext context) {
        this.context = context;
        UiUtils.applyCanvasBackground(this);
        setLayout(new MigLayout("insets 16, gap 14, fill", "[grow]", "[][grow 56][grow 44]"));
        initUi();
    }

    private void initUi() {
        Role role = context.getSessionContext().getCurrentUser().map(u -> u.role()).orElse(Role.SALES_STAFF);

        JPanel toolbar = UiUtils.createToolbarCard();
        JPanel leftActions = new JPanel(new MigLayout("insets 0, gap 4", "[][][][]"));
        leftActions.setOpaque(false);

        JButton btnExchange = UiUtils.toolbarActionButton("Đổi size", "act-exchange");
        btnExchange.setEnabled(role == Role.ADMIN || role == Role.SALES_STAFF);
        btnExchange.addActionListener(e -> openSizeExchangeDialog());

        JButton btnCancel = UiUtils.toolbarActionButton("Hủy đơn", "act-delete");
        btnCancel.setEnabled(role == Role.ADMIN);
        btnCancel.addActionListener(e -> cancelSelectedOrder());

        JButton btnPdf = UiUtils.toolbarActionButton("Xuất PDF", "act-pdf");
        btnPdf.addActionListener(e -> exportSelectedPdf());

        JButton btnExcel = UiUtils.toolbarActionButton("Xuất Excel", "act-excel-export");
        btnExcel.addActionListener(e -> exportExcel());

        leftActions.add(btnExchange);
        leftActions.add(btnCancel);
        leftActions.add(btnPdf);
        leftActions.add(btnExcel);

        JPanel rightFilters = new JPanel(new MigLayout("insets 0, gap 8, fillx", "[][grow][]"));
        rightFilters.setOpaque(false);
        cboStatus.addActionListener(e -> { if (cboStatus.isPopupVisible()) refreshData(); });
        txtSearch.addActionListener(e -> refreshData());
        JButton btnRefresh = UiUtils.refreshButton();
        btnRefresh.addActionListener(e -> {
            txtSearch.setText("");
            cboStatus.setSelectedIndex(0);
            refreshData();
        });

        rightFilters.add(cboStatus, "w 155!, h 38!");
        rightFilters.add(txtSearch, "w 200:260:, growx, h 38!");
        rightFilters.add(btnRefresh, "h 38!");

        toolbar.add(leftActions);
        toolbar.add(new JLabel(), "growx");
        toolbar.add(rightFilters, "growx");
        add(toolbar, "growx, wrap");

        tblOrders.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                loadSelectedOrderDetails();
            }
        });
        if (role == Role.ADMIN || role == Role.SALES_STAFF) {
            UiUtils.onDoubleClick(tblItems, this::openSizeExchangeDialog);
        }
        add(UiUtils.wrapTableInCard(tblOrders, "Danh sách Hóa đơn bán hàng"), "grow, wrap");
        add(UiUtils.wrapTableInCard(tblItems, "Chi tiết sản phẩm trong hóa đơn (nhấp đúp dòng để Đổi size)"), "grow");
    }

    public void refreshData() {
        String kw = txtSearch.getText();
        OrderStatus st = cboStatus.getSelectedItem() instanceof OrderStatus os ? os : null;

        AsyncTask.run(this, () -> context.getOrderService().searchOrders(kw, st, null, null, null, 0, 150).items(),
                orders -> {
                    displayedOrders = orders;
                    selectedOrder = null;
                    orderModel.setRowCount(0);
                    itemModel.setRowCount(0);
                    for (Order o : orders) {
                        orderModel.addRow(new Object[]{
                                o.orderCode(),
                                UiUtils.formatDateTime(o.createdAt()),
                                o.customerName() != null ? o.customerName() : "Khách lẻ",
                                o.employeeName(),
                                o.paymentMethod().getDisplayName(),
                                UiUtils.formatVnd(o.subtotal()),
                                UiUtils.formatVnd(o.discountAmount()),
                                UiUtils.formatVnd(o.totalAmount()),
                                o.status().name()
                        });
                    }
                });
    }

    private void loadSelectedOrderDetails() {
        int row = tblOrders.getSelectedRow();
        if (row < 0 || row >= displayedOrders.size()) {
            selectedOrder = null;
            itemModel.setRowCount(0);
            return;
        }
        long id = displayedOrders.get(row).id();
        AsyncTask.run(this, () -> context.getOrderService().getOrder(id), order -> {
            selectedOrder = order;
            itemModel.setRowCount(0);
            for (OrderItem item : order.items()) {
                itemModel.addRow(new Object[]{
                        item.sku(), item.productName(), item.color() + " / " + item.size(),
                        item.quantity(), UiUtils.formatVnd(item.unitPrice()),
                        UiUtils.formatVnd(item.discountAmount()), UiUtils.formatVnd(item.lineTotal()),
                        UiUtils.formatVnd(item.grossProfit())
                });
            }
        });
    }

    private void openSizeExchangeDialog() {
        if (selectedOrder == null || selectedOrder.status() != OrderStatus.COMPLETED) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 hóa đơn COMPLETED để đổi size.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int itemRow = tblItems.getSelectedRow();
        if (itemRow < 0 || itemRow >= selectedOrder.items().size()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 dòng giày trong bảng chi tiết bên dưới để đổi size.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        OrderItem oldItem = selectedOrder.items().get(itemRow);

        AsyncTask.run(this, () -> {
            ProductVariant oldVar = context.getProductVariantRepository().findById(oldItem.variantId()).orElseThrow();
            List<ProductVariant> siblings = context.getCatalogService().listVariantsByProduct(oldVar.productId(), true)
                    .stream()
                    .filter(v -> v.id() != oldVar.id() && v.stockQuantity() > 0
                            && v.sellingPrice().compareTo(oldVar.sellingPrice()) == 0)
                    .toList();
            return new Object[]{oldVar, siblings};
        }, res -> {
            ProductVariant oldVar = (ProductVariant) res[0];
            @SuppressWarnings("unchecked")
            List<ProductVariant> siblings = (List<ProductVariant>) res[1];
            if (siblings.isEmpty()) {
                JOptionPane.showMessageDialog(this, "Không còn size/màu khác cùng mẫu và cùng giá còn hàng trong kho.", "Không thể đổi", JOptionPane.WARNING_MESSAGE);
                return;
            }

            JTextField txtOld = new JTextField(oldVar.sku() + " (" + oldVar.color() + " / Size " + oldVar.size() + ")");
            txtOld.setEditable(false);
            JComboBox<String> cboNew = new JComboBox<>(
                    siblings.stream().map(v -> v.sku() + " — " + v.color() + " / Size " + v.size() + " (Tồn: " + v.stockQuantity() + ")").toArray(String[]::new)
            );
            JSpinner spQty = new JSpinner(new SpinnerNumberModel(1, 1, oldItem.quantity(), 1));
            JTextField txtReason = new JTextField("Khách đổi size vừa chân hơn");

            JPanel form = new JPanel(new MigLayout("insets 0, gap 14, wrap 1, fillx", "[grow, fill]"));
            form.add(StyledDialog.fieldGroup("Sản phẩm cũ", txtOld));
            form.add(StyledDialog.fieldGroup("Đổi sang size mới *", cboNew));
            form.add(StyledDialog.fieldGroup("Số lượng đổi", spQty));
            form.add(StyledDialog.fieldGroup("Lý do đổi", txtReason));

            if (!StyledDialog.showConfirmForm(this, "Đổi size giày — " + selectedOrder.orderCode(), form, "Xác nhận đổi", "Huỷ bỏ", 520)) {
                return;
            }
            ProductVariant targetVar = siblings.get(cboNew.getSelectedIndex());
            int qty = (Integer) spQty.getValue();

            AsyncTask.run(this, () -> context.getOrderService().exchangeShoeSize(
                    selectedOrder.id(), oldVar.id(), targetVar.id(), qty, txtReason.getText()
            ), updated -> {
                JOptionPane.showMessageDialog(this,
                        "Đổi size thành công! Tồn kho size " + oldVar.size() + " đã cộng +" + qty
                                + " và size " + targetVar.size() + " đã trừ -" + qty + ".",
                        "Thành công", JOptionPane.INFORMATION_MESSAGE);
                loadSelectedOrderDetails();
            });
        });
    }

    private void cancelSelectedOrder() {
        if (selectedOrder == null) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 hóa đơn để hủy.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String reason = JOptionPane.showInputDialog(this, "Nhập lý do hủy hóa đơn " + selectedOrder.orderCode() + ":");
        if (reason == null || reason.isBlank()) return;

        AsyncTask.run(this, () -> context.getOrderService().cancelOrder(selectedOrder.id(), reason), cancelled -> {
            JOptionPane.showMessageDialog(this, "Đã hủy hóa đơn " + cancelled.orderCode() + " và hoàn tồn kho.", "Thành công", JOptionPane.INFORMATION_MESSAGE);
            refreshData();
        });
    }

    private void exportSelectedPdf() {
        if (selectedOrder == null) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 hóa đơn để xuất PDF.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Path out = UiUtils.chooseSaveFile(this, selectedOrder.orderCode() + ".pdf", "PDF Document (*.pdf)", "pdf");
        if (out == null) return;

        AsyncTask.runVoid(this,
                () -> context.getPdfReportService().exportOrderInvoice(selectedOrder, out),
                () -> UiUtils.openFileInDesktop(this, out));
    }

    private void exportExcel() {
        Path out = UiUtils.chooseSaveFile(this, "DanhSachHoaDon.xlsx", "Excel Workbook (*.xlsx)", "xlsx");
        if (out == null) return;
        List<String> headers = List.of("Mã HĐ", "Ngày lập", "Khách hàng", "Thu ngân", "Thanh toán", "Tạm tính", "Giảm giá", "Tổng tiền", "Trạng thái");
        List<List<Object>> rows = new ArrayList<>();
        for (Order o : displayedOrders) {
            rows.add(List.of(o.orderCode(), UiUtils.formatDateTime(o.createdAt()),
                    o.customerName() != null ? o.customerName() : "Khách lẻ", o.employeeName(),
                    o.paymentMethod().getDisplayName(), o.subtotal(), o.discountAmount(), o.totalAmount(), o.status().name()));
        }
        AsyncTask.runVoid(this,
                () -> context.getExcelService().exportTable("HoaDon", headers, rows, out),
                () -> UiUtils.openFileInDesktop(this, out));
    }
}
