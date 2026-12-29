package com.loopy.shoestore.ui.inventory;

import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.domain.ProductVariant;
import com.loopy.shoestore.domain.PurchaseLineInput;
import com.loopy.shoestore.domain.PurchaseOrder;
import com.loopy.shoestore.domain.PurchaseOrderItem;
import com.loopy.shoestore.domain.PurchaseOrderStatus;
import com.loopy.shoestore.domain.Role;
import com.loopy.shoestore.domain.StockMovement;
import com.loopy.shoestore.domain.Supplier;
import com.loopy.shoestore.domain.VariantFilter;
import com.loopy.shoestore.ui.common.AsyncTask;
import com.loopy.shoestore.ui.common.StyledDialog;
import com.loopy.shoestore.ui.common.UiUtils;
import com.loopy.shoestore.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Clean White-Card Purchase Order manager (DRAFT -> COMPLETED / CANCELLED) + Stock Movement Ledger.
 */
public class PurchaseOrderPanel extends JPanel {

    private final AppContext context;

    private final DefaultTableModel poModel = new DefaultTableModel(
            new Object[]{"Mã PN", "Nhà cung cấp", "Nhân viên", "Tổng tiền", "Trạng thái", "Ngày tạo", "Hoàn tất lúc"}, 0
    ) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable tblPo = new JTable(poModel);

    private final DefaultTableModel itemModel = new DefaultTableModel(
            new Object[]{"SKU", "Sản phẩm", "Màu / Size", "Số lượng", "Giá nhập", "Thành tiền"}, 0
    ) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable tblItems = new JTable(itemModel);

    private List<PurchaseOrder> displayedPos = List.of();
    private PurchaseOrder selectedPo;

    public PurchaseOrderPanel(AppContext context) {
        this.context = context;
        UiUtils.applyCanvasBackground(this);
        setLayout(new MigLayout("insets 16, gap 14, fill", "[grow]", "[][grow 54][grow 46]"));
        initUi();
    }

    private void initUi() {
        Role role = context.getSessionContext().getCurrentUser().map(u -> u.role()).orElse(Role.SALES_STAFF);
        boolean canEdit = role == Role.ADMIN || role == Role.WAREHOUSE_STAFF;

        JPanel toolbar = UiUtils.createToolbarCard();
        JPanel leftActions = new JPanel(new MigLayout("insets 0, gap 4", "[][][][][]"));
        leftActions.setOpaque(false);

        JButton btnCreate = UiUtils.toolbarActionButton("Thêm", "act-add");
        btnCreate.setEnabled(canEdit);
        btnCreate.setToolTipText("Tạo phiếu nhập kho nháp mới");
        btnCreate.addActionListener(e -> openCreateDraftDialog());

        JButton btnComplete = UiUtils.toolbarActionButton("Nhập kho", "act-check");
        btnComplete.setEnabled(canEdit);
        btnComplete.addActionListener(e -> completeSelectedPo());

        JButton btnCancel = UiUtils.toolbarActionButton("Hủy phiếu", "act-delete");
        btnCancel.setEnabled(canEdit);
        btnCancel.addActionListener(e -> cancelSelectedPo());

        JButton btnStockCard = UiUtils.toolbarActionButton("Thẻ kho", "act-ledger");
        btnStockCard.addActionListener(e -> openStockMovementsDialog());

        JButton btnPdf = UiUtils.toolbarActionButton("Xuất PDF", "act-pdf");
        btnPdf.addActionListener(e -> exportSelectedPdf());

        leftActions.add(btnCreate);
        leftActions.add(btnComplete);
        leftActions.add(btnCancel);
        leftActions.add(btnStockCard);
        leftActions.add(btnPdf);

        JButton btnRefresh = UiUtils.refreshButton();
        btnRefresh.addActionListener(e -> refreshData());

        toolbar.add(leftActions);
        toolbar.add(new JLabel(), "growx");
        toolbar.add(btnRefresh, "h 38!");
        add(toolbar, "growx, wrap");

        tblPo.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) loadSelectedDetails();
        });
        add(UiUtils.wrapTableInCard(tblPo, "Danh sách Phiếu nhập kho"), "grow, wrap");
        add(UiUtils.wrapTableInCard(tblItems, "Chi tiết lô hàng trong phiếu nhập"), "grow");
    }

    public void refreshData() {
        AsyncTask.run(this, () -> context.getPurchaseOrderService().searchPurchaseOrders(null, null, null, null, null, 0, 100).items(),
                list -> {
                    displayedPos = list;
                    selectedPo = null;
                    poModel.setRowCount(0);
                    itemModel.setRowCount(0);
                    for (PurchaseOrder po : list) {
                        poModel.addRow(new Object[]{
                                po.poCode(), po.supplierName(), po.employeeName(),
                                UiUtils.formatVnd(po.totalAmount()), po.status().name(),
                                UiUtils.formatDateTime(po.createdAt()), UiUtils.formatDateTime(po.completedAt())
                        });
                    }
                });
    }

    private void loadSelectedDetails() {
        int row = tblPo.getSelectedRow();
        if (row < 0 || row >= displayedPos.size()) {
            selectedPo = null;
            itemModel.setRowCount(0);
            return;
        }
        long id = displayedPos.get(row).id();
        AsyncTask.run(this, () -> context.getPurchaseOrderService().getPurchaseOrder(id), po -> {
            selectedPo = po;
            itemModel.setRowCount(0);
            for (PurchaseOrderItem item : po.items()) {
                itemModel.addRow(new Object[]{
                        item.sku(), item.productName(), item.color() + " / " + item.size(),
                        item.quantity(), UiUtils.formatVnd(item.importPrice()), UiUtils.formatVnd(item.lineTotal())
                });
            }
        });
    }

    private void openCreateDraftDialog() {
        AsyncTask.run(this, () -> {
            List<Supplier> suppliers = context.getSupplierService().listActiveSuppliers();
            List<ProductVariant> variants = context.getCatalogService().searchVariants(VariantFilter.defaultActive(), 0, 200).items();
            return new Object[]{suppliers, variants};
        }, res -> {
            @SuppressWarnings("unchecked")
            List<Supplier> suppliers = (List<Supplier>) res[0];
            @SuppressWarnings("unchecked")
            List<ProductVariant> variants = (List<ProductVariant>) res[1];
            if (suppliers.isEmpty() || variants.isEmpty()) {
                JOptionPane.showMessageDialog(this, "Cần có ít nhất 1 Nhà cung cấp và 1 Biến thể giày.", "Thông báo", JOptionPane.WARNING_MESSAGE);
                return;
            }

            JDialog dlg = new JDialog(SwingUtilities.getWindowAncestor(this), "Tạo phiếu nhập kho (Nháp)", JDialog.ModalityType.APPLICATION_MODAL);
            dlg.setSize(820, 560);
            dlg.setLocationRelativeTo(this);
            dlg.setLayout(new BorderLayout());
            dlg.getContentPane().setBackground(Color.WHITE);
            dlg.add(StyledDialog.createBanner("Tạo phiếu nhập kho mới (Nháp)"), BorderLayout.NORTH);

            JPanel content = new JPanel(new MigLayout("insets 18 24 12 24, gap 12, fill", "[grow]", "[][][grow]"));
            content.setBackground(Color.WHITE);

            JComboBox<Supplier> cboSup = new JComboBox<>(suppliers.toArray(Supplier[]::new));
            JTextField txtNote = new JTextField();

            JPanel head = new JPanel(new MigLayout("insets 0, gap 14, fillx", "[grow, fill][grow, fill]"));
            head.setOpaque(false);
            head.add(StyledDialog.fieldGroup("Nhà cung cấp *", cboSup));
            head.add(StyledDialog.fieldGroup("Ghi chú lô nhập", txtNote));
            content.add(head, "growx, wrap");

            JComboBox<String> cboVar = new JComboBox<>(variants.stream()
                    .map(v -> v.sku() + " — " + v.productName() + " (" + v.color() + "/" + v.size() + ") | Tồn: " + v.stockQuantity())
                    .toArray(String[]::new));
            JSpinner spQty = new JSpinner(new SpinnerNumberModel(10, 1, 1000, 1));
            JTextField txtImportPrice = new JTextField("1500000");

            DefaultTableModel draftLinesModel = new DefaultTableModel(new Object[]{"SKU", "Sản phẩm", "SL", "Giá nhập", "Thành tiền"}, 0) {
                @Override public boolean isCellEditable(int r, int c) { return false; }
            };
            JTable tblLines = new JTable(draftLinesModel);
            UiUtils.styleTable(tblLines);
            List<PurchaseLineInput> draftLines = new ArrayList<>();

            JButton btnAddLine = UiUtils.primaryButton("Thêm dòng", "act-add");
            btnAddLine.addActionListener(e -> {
                try {
                    ProductVariant chosen = variants.get(cboVar.getSelectedIndex());
                    int qty = (Integer) spQty.getValue();
                    BigDecimal price = UiUtils.parseMoneyField(txtImportPrice.getText(), "Đơn giá nhập");
                    if (draftLines.stream().anyMatch(l -> l.variantId() == chosen.id())) {
                        JOptionPane.showMessageDialog(dlg, "SKU " + chosen.sku() + " đã có trong phiếu.", "Trùng SKU", JOptionPane.WARNING_MESSAGE);
                        return;
                    }
                    draftLines.add(new PurchaseLineInput(chosen.id(), qty, price));
                    draftLinesModel.addRow(new Object[]{
                            chosen.sku(), chosen.productName(), qty, UiUtils.formatVnd(price),
                            UiUtils.formatVnd(price.multiply(BigDecimal.valueOf(qty)))
                    });
                } catch (Exception ex) {
                    AsyncTask.handleError(dlg, ex);
                }
            });

            JPanel addBar = new JPanel(new MigLayout("insets 0, gap 10, fillx", "[grow][90!][130!][]", "[]"));
            addBar.setOpaque(false);
            addBar.add(StyledDialog.fieldGroup("Biến thể giày (SKU)", cboVar), "growx");
            addBar.add(StyledDialog.fieldGroup("Số lượng", spQty), "growx");
            addBar.add(StyledDialog.fieldGroup("Đơn giá nhập", txtImportPrice), "growx");
            addBar.add(btnAddLine, "aligny bottom, h 36!");
            content.add(addBar, "growx, wrap");

            JScrollPane linesScroll = new JScrollPane(tblLines);
            linesScroll.setBorder(BorderFactory.createLineBorder(ThemeManager.BORDER_LIGHT, 1, true));
            linesScroll.getViewport().setBackground(Color.WHITE);
            content.add(linesScroll, "grow");
            dlg.add(content, BorderLayout.CENTER);

            JPanel footer = new JPanel(new MigLayout("insets 8 24 20 24, align center", "[][]"));
            footer.setBackground(Color.WHITE);
            JButton btnSaveDraft = UiUtils.primaryButton("Lưu phiếu nháp");
            btnSaveDraft.addActionListener(e -> {
                Supplier sup = (Supplier) cboSup.getSelectedItem();
                AsyncTask.run(dlg, () -> context.getPurchaseOrderService().createDraft(sup.id(), draftLines, txtNote.getText()),
                        created -> {
                            dlg.dispose();
                            JOptionPane.showMessageDialog(this, "Đã tạo phiếu nhập nháp " + created.poCode()
                                    + ".\nNhấn 'NHẬP KHO' trên thanh công cụ để hoàn tất cộng tồn và tính giá vốn bình quân.", "Thành công", JOptionPane.INFORMATION_MESSAGE);
                            refreshData();
                        });
            });
            JButton btnCancelDlg = UiUtils.dangerButton("Huỷ bỏ");
            btnCancelDlg.addActionListener(e -> dlg.dispose());
            footer.add(btnSaveDraft, "h 40!, w 160!");
            footer.add(btnCancelDlg, "h 40!, w 130!, gapleft 12");
            dlg.add(footer, BorderLayout.SOUTH);

            dlg.setVisible(true);
        });
    }

    private void completeSelectedPo() {
        if (selectedPo == null || selectedPo.status() != PurchaseOrderStatus.DRAFT) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 phiếu nhập đang ở trạng thái DRAFT.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(this,
                "Xác nhận hoàn tất nhập kho phiếu " + selectedPo.poCode()
                        + "?\nHệ thống sẽ cộng tồn kho, tính lại giá vốn bình quân gia quyền và ghi thẻ kho.",
                "Xác nhận nhập kho", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        AsyncTask.run(this, () -> context.getPurchaseOrderService().completePurchaseOrder(selectedPo.id()), completed -> {
            JOptionPane.showMessageDialog(this, "Nhập kho thành công phiếu " + completed.poCode() + "!", "Thành công", JOptionPane.INFORMATION_MESSAGE);
            refreshData();
        });
    }

    private void cancelSelectedPo() {
        if (selectedPo == null || selectedPo.status() != PurchaseOrderStatus.DRAFT) {
            JOptionPane.showMessageDialog(this, "Chỉ có thể hủy phiếu nhập ở trạng thái DRAFT.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String reason = JOptionPane.showInputDialog(this, "Nhập lý do hủy phiếu nhập " + selectedPo.poCode() + ":");
        if (reason == null || reason.isBlank()) return;
        AsyncTask.run(this, () -> context.getPurchaseOrderService().cancelDraft(selectedPo.id(), reason), cancelled -> {
            JOptionPane.showMessageDialog(this, "Đã hủy phiếu nhập " + cancelled.poCode(), "Thành công", JOptionPane.INFORMATION_MESSAGE);
            refreshData();
        });
    }

    private void openStockMovementsDialog() {
        AsyncTask.run(this, () -> context.getPurchaseOrderService().searchStockMovements(null, null, null, null, 0, 150).items(),
                movements -> {
                    DefaultTableModel m = new DefaultTableModel(
                            new Object[]{"Thời gian", "SKU", "Sản phẩm", "Màu/Size", "Loại biến động", "Thay đổi", "Tồn sau GD", "Mã chứng từ", "Người thực hiện"}, 0
                    ) {
                        @Override public boolean isCellEditable(int r, int c) { return false; }
                    };
                    for (StockMovement sm : movements) {
                        m.addRow(new Object[]{
                                UiUtils.formatDateTime(sm.createdAt()), sm.sku(), sm.productName(),
                                sm.color() + "/" + sm.size(), sm.movementType().name(),
                                (sm.quantityChange() > 0 ? "+" : "") + sm.quantityChange(),
                                sm.balanceAfter(), sm.referenceCode(), sm.createdByName()
                        });
                    }
                    JTable tbl = new JTable(m);
                    UiUtils.styleTable(tbl);
                    JScrollPane sp = new JScrollPane(tbl);
                    sp.setBorder(BorderFactory.createLineBorder(ThemeManager.BORDER_LIGHT, 1, true));
                    sp.getViewport().setBackground(Color.WHITE);
                    StyledDialog.showViewer(this, "Thẻ kho — Lịch sử biến động tồn kho", sp, 980, 560);
                });
    }

    private void exportSelectedPdf() {
        if (selectedPo == null) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 phiếu nhập để xuất PDF.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Path out = UiUtils.chooseSaveFile(this, selectedPo.poCode() + ".pdf", "PDF Document (*.pdf)", "pdf");
        if (out == null) return;
        AsyncTask.runVoid(this,
                () -> context.getPdfReportService().exportPurchaseOrder(selectedPo, out),
                () -> UiUtils.openFileInDesktop(this, out));
    }
}
