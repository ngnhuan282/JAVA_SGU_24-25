package com.loopy.shoestore.ui.inventory;

import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.domain.ProductVariant;
import com.loopy.shoestore.domain.PurchaseLineInput;
import com.loopy.shoestore.domain.PurchaseOrder;
import com.loopy.shoestore.domain.PurchaseOrderItem;
import com.loopy.shoestore.domain.PurchaseOrderStatus;
import com.loopy.shoestore.domain.StockMovement;
import com.loopy.shoestore.domain.Supplier;
import com.loopy.shoestore.domain.VariantFilter;
import com.loopy.shoestore.ui.common.AsyncTask;
import com.loopy.shoestore.ui.common.PaginationBar;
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
 * Full-CRUD Purchase Order manager (Thêm / Sửa nháp / Nhập kho / Hủy phiếu / Thẻ kho / PDF)
 * with dynamic RBAC, Status & Supplier filter dropdowns, and search.
 */
public class PurchaseOrderPanel extends JPanel {

    private final AppContext context;

    private final JComboBox<Object> cboStatusFilter = UiUtils.styleFilterCombo(new JComboBox<>(
            new Object[]{"Tất cả trạng thái", PurchaseOrderStatus.DRAFT, PurchaseOrderStatus.COMPLETED, PurchaseOrderStatus.CANCELLED}
    ));
    private final JComboBox<Object> cboSupplierFilter = UiUtils.styleFilterCombo(new JComboBox<>());
    private final JTextField txtSearch = UiUtils.searchField("Tìm mã PN, nhà cung cấp...");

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
    private final PaginationBar paginationBar = new PaginationBar(15, this::searchPurchaseOrders);

    private List<PurchaseOrder> displayedPos = List.of();
    private PurchaseOrder selectedPo;
    private boolean suppressFilterEvents = false;

    public PurchaseOrderPanel(AppContext context) {
        this.context = context;
        UiUtils.applyCanvasBackground(this);
        setLayout(new MigLayout("insets 16, gap 14, fill", "[grow]", "[][grow 54][grow 46]"));
        initUi();
    }

    private void initUi() {
        SessionContext sc = context.getSessionContext();
        boolean canCreate = sc.hasPermission(AppModule.PURCHASE, PermissionAction.CREATE);
        boolean canUpdate = sc.hasPermission(AppModule.PURCHASE, PermissionAction.UPDATE);
        boolean canDelete = sc.hasPermission(AppModule.PURCHASE, PermissionAction.DELETE);

        JPanel toolbar = UiUtils.createToolbarCard();
        JPanel leftActions = new JPanel(new MigLayout("insets 0, gap 2", "[][][][][][]"));
        leftActions.setOpaque(false);

        JButton btnCreate = UiUtils.toolbarActionButton("Thêm", "act-add");
        btnCreate.setEnabled(canCreate);
        btnCreate.setToolTipText("Tạo phiếu nhập kho nháp mới");
        btnCreate.addActionListener(e -> openDraftDialog(null));

        JButton btnEdit = UiUtils.toolbarActionButton("Sửa", "act-edit");
        btnEdit.setEnabled(canUpdate);
        btnEdit.setToolTipText("Chỉnh sửa phiếu nhập ở trạng thái DRAFT");
        btnEdit.addActionListener(e -> editSelectedDraft());

        JButton btnComplete = UiUtils.toolbarActionButton("Nhập kho", "act-check");
        btnComplete.setEnabled(canUpdate);
        btnComplete.addActionListener(e -> completeSelectedPo());

        JButton btnCancel = UiUtils.toolbarActionButton("Xóa / Hủy", "act-delete");
        btnCancel.setEnabled(canDelete);
        btnCancel.setToolTipText("Hủy phiếu nhập đang ở trạng thái DRAFT");
        btnCancel.addActionListener(e -> cancelSelectedPo());

        JButton btnStockCard = UiUtils.toolbarActionButton("Thẻ kho", "act-ledger");
        btnStockCard.addActionListener(e -> openStockMovementsDialog());

        JButton btnPdf = UiUtils.toolbarActionButton("Xuất PDF", "act-pdf");
        btnPdf.addActionListener(e -> exportSelectedPdf());

        leftActions.add(btnCreate);
        leftActions.add(btnEdit);
        leftActions.add(btnComplete);
        leftActions.add(btnCancel);
        leftActions.add(btnStockCard);
        leftActions.add(btnPdf);

        JPanel rightFilters = new JPanel(new MigLayout("insets 0, gap 8, fillx", "[][][grow][]"));
        rightFilters.setOpaque(false);
        cboStatusFilter.addActionListener(e -> { if (!suppressFilterEvents) { paginationBar.resetToFirstPage(); searchPurchaseOrders(); } });
        cboSupplierFilter.addActionListener(e -> { if (!suppressFilterEvents) { paginationBar.resetToFirstPage(); searchPurchaseOrders(); } });
        txtSearch.addActionListener(e -> { paginationBar.resetToFirstPage(); searchPurchaseOrders(); });

        JButton btnRefresh = UiUtils.refreshButton();
        btnRefresh.addActionListener(e -> {
            suppressFilterEvents = true;
            txtSearch.setText("");
            cboStatusFilter.setSelectedIndex(0);
            if (cboSupplierFilter.getItemCount() > 0) cboSupplierFilter.setSelectedIndex(0);
            suppressFilterEvents = false;
            paginationBar.resetToFirstPage();
            refreshData();
        });

        rightFilters.add(cboStatusFilter, "w 125!, h 38!");
        rightFilters.add(cboSupplierFilter, "w 135!, h 38!");
        rightFilters.add(txtSearch, "w 100:170:, growx, h 38!");
        rightFilters.add(btnRefresh, "h 38!");

        toolbar.add(leftActions);
        toolbar.add(new JLabel(), "growx");
        toolbar.add(rightFilters, "growx, wmin 0");
        add(toolbar, "growx, wmin 0, wrap");

        tblPo.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) loadSelectedDetails();
        });
        if (canUpdate) {
            UiUtils.onDoubleClick(tblPo, () -> {
                if (selectedPo != null && selectedPo.status() == PurchaseOrderStatus.DRAFT) {
                    openDraftDialog(selectedPo);
                }
            });
        }
        add(UiUtils.wrapTableInCard(tblPo, "Danh sách Phiếu nhập kho (nhấp đúp phiếu DRAFT để Sửa)", paginationBar), "grow, wrap");
        add(UiUtils.wrapTableInCard(tblItems, "Chi tiết lô hàng trong phiếu nhập"), "grow");
    }

    public void refreshData() {
        AsyncTask.run(this, () -> context.getSupplierService().listActiveSuppliers(), suppliers -> {
            suppressFilterEvents = true;
            Object prev = cboSupplierFilter.getSelectedItem();
            cboSupplierFilter.removeAllItems();
            cboSupplierFilter.addItem("Tất cả nhà cung cấp");
            suppliers.forEach(cboSupplierFilter::addItem);
            if (prev instanceof Supplier ps) {
                suppliers.stream().filter(s -> s.id() == ps.id()).findFirst().ifPresent(cboSupplierFilter::setSelectedItem);
            }
            suppressFilterEvents = false;
            searchPurchaseOrders();
        });
    }

    private void searchPurchaseOrders() {
        String kw = txtSearch.getText();
        Long supplierId = cboSupplierFilter.getSelectedItem() instanceof Supplier s ? s.id() : null;
        PurchaseOrderStatus status = cboStatusFilter.getSelectedItem() instanceof PurchaseOrderStatus st ? st : null;
        int reqPage = paginationBar.getCurrentPage();
        int reqSize = paginationBar.getPageSize();

        AsyncTask.run(this, () -> context.getPurchaseOrderService()
                        .searchPurchaseOrders(kw, supplierId, status, null, null, reqPage, reqSize),
                (PageResult<PurchaseOrder> pageRes) -> {
                    displayedPos = pageRes.items();
                    paginationBar.update(pageRes.page(), pageRes.totalElements());
                    selectedPo = null;
                    poModel.setRowCount(0);
                    itemModel.setRowCount(0);
                    for (PurchaseOrder po : displayedPos) {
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

    private void editSelectedDraft() {
        if (selectedPo == null || selectedPo.status() != PurchaseOrderStatus.DRAFT) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 phiếu nhập ở trạng thái DRAFT để sửa.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        openDraftDialog(selectedPo);
    }

    private void openDraftDialog(PurchaseOrder existingDraft) {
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

            boolean isEdit = existingDraft != null;
            String dlgTitle = isEdit ? "Cập nhật phiếu nhập nháp " + existingDraft.poCode() : "Tạo phiếu nhập kho mới (Nháp)";
            JDialog dlg = new JDialog(SwingUtilities.getWindowAncestor(this), dlgTitle, JDialog.ModalityType.APPLICATION_MODAL);
            dlg.setLayout(new BorderLayout());
            dlg.getContentPane().setBackground(Color.WHITE);
            dlg.add(StyledDialog.createBanner(dlgTitle), BorderLayout.NORTH);

            JPanel content = new JPanel(new MigLayout("insets 18 24 12 24, gap 12, fill", "[grow, fill]", "[][][grow]"));
            content.setBackground(Color.WHITE);

            JComboBox<Supplier> cboSup = UiUtils.styleFilterCombo(new JComboBox<>(suppliers.toArray(Supplier[]::new)));
            if (isEdit) {
                suppliers.stream().filter(s -> s.id() == existingDraft.supplierId()).findFirst().ifPresent(cboSup::setSelectedItem);
            }
            JTextField txtNote = new JTextField(isEdit && existingDraft.note() != null ? existingDraft.note() : "");

            JPanel head = new JPanel(new MigLayout("insets 0, gap 14, fillx", "[50%, grow, fill][50%, grow, fill]"));
            head.setOpaque(false);
            head.add(StyledDialog.fieldGroup("Nhà cung cấp *", cboSup), "growx, wmin 0");
            head.add(StyledDialog.fieldGroup("Ghi chú lô nhập", txtNote), "growx, wmin 0");
            content.add(head, "growx, wmin 0, wrap");

            JComboBox<String> cboVar = UiUtils.styleFilterCombo(new JComboBox<>(variants.stream()
                    .map(v -> v.sku() + " — " + v.productName() + " (" + v.color() + "/" + v.size() + ") | Tồn: " + v.stockQuantity())
                    .toArray(String[]::new)));
            cboVar.setPrototypeDisplayValue("ADID-SP010-GRY-40 — Adidas Samba OG (Xám/40) | Tồn: 99");
            JSpinner spQty = new JSpinner(new SpinnerNumberModel(10, 1, 1000, 1));
            JTextField txtImportPrice = new JTextField("1500000");

            DefaultTableModel draftLinesModel = new DefaultTableModel(new Object[]{"SKU", "Sản phẩm", "SL", "Giá nhập", "Thành tiền"}, 0) {
                @Override public boolean isCellEditable(int r, int c) { return false; }
            };
            JTable tblLines = new JTable(draftLinesModel);
            UiUtils.styleTable(tblLines);
            tblLines.getColumnModel().getColumn(0).setPreferredWidth(155);
            tblLines.getColumnModel().getColumn(1).setPreferredWidth(240);
            tblLines.getColumnModel().getColumn(2).setPreferredWidth(60);
            tblLines.getColumnModel().getColumn(3).setPreferredWidth(120);
            tblLines.getColumnModel().getColumn(4).setPreferredWidth(130);
            List<PurchaseLineInput> draftLines = new ArrayList<>();

            if (isEdit) {
                for (PurchaseOrderItem it : existingDraft.items()) {
                    draftLines.add(new PurchaseLineInput(it.variantId(), it.quantity(), it.importPrice()));
                    draftLinesModel.addRow(new Object[]{
                            it.sku(), it.productName(), it.quantity(),
                            UiUtils.formatVnd(it.importPrice()), UiUtils.formatVnd(it.lineTotal())
                    });
                }
            }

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

            JButton btnRemoveLine = UiUtils.dangerButton("Xóa dòng");
            btnRemoveLine.addActionListener(e -> {
                int r = tblLines.getSelectedRow();
                if (r >= 0 && r < draftLines.size()) {
                    draftLines.remove(r);
                    draftLinesModel.removeRow(r);
                }
            });

            JPanel addBar = new JPanel(new MigLayout("insets 0, gap 8, fillx", "[grow, fill][76!][120!][][]", "[]"));
            addBar.setOpaque(false);
            addBar.add(StyledDialog.fieldGroup("Biến thể giày (SKU)", cboVar), "growx, wmin 0");
            addBar.add(StyledDialog.fieldGroup("Số lượng", spQty), "growx");
            addBar.add(StyledDialog.fieldGroup("Đơn giá nhập", txtImportPrice), "growx");
            addBar.add(btnAddLine, "aligny bottom, h 36!");
            addBar.add(btnRemoveLine, "aligny bottom, h 36!");
            content.add(addBar, "growx, wmin 0, wrap");

            JScrollPane linesScroll = new JScrollPane(tblLines);
            linesScroll.setBorder(BorderFactory.createLineBorder(ThemeManager.BORDER_LIGHT, 1, true));
            linesScroll.getViewport().setBackground(Color.WHITE);
            content.add(linesScroll, "grow, wmin 0");
            dlg.add(content, BorderLayout.CENTER);

            JPanel footer = new JPanel(new MigLayout("insets 8 24 20 24, align center", "[][]"));
            footer.setBackground(Color.WHITE);
            JButton btnSaveDraft = UiUtils.primaryButton(isEdit ? "Cập nhật nháp" : "Lưu phiếu nháp");
            btnSaveDraft.addActionListener(e -> {
                Supplier sup = (Supplier) cboSup.getSelectedItem();
                AsyncTask.run(dlg, () -> isEdit
                                ? context.getPurchaseOrderService().updateDraft(existingDraft.id(), sup.id(), draftLines, txtNote.getText())
                                : context.getPurchaseOrderService().createDraft(sup.id(), draftLines, txtNote.getText()),
                        saved -> {
                            dlg.dispose();
                            JOptionPane.showMessageDialog(this, "Đã lưu phiếu nhập nháp " + saved.poCode() + " thành công!", "Thành công", JOptionPane.INFORMATION_MESSAGE);
                            searchPurchaseOrders();
                        });
            });
            JButton btnCancelDlg = UiUtils.dangerButton("Huỷ bỏ");
            btnCancelDlg.addActionListener(e -> dlg.dispose());
            footer.add(btnSaveDraft, "h 40!, w 160!");
            footer.add(btnCancelDlg, "h 40!, w 130!, gapleft 12");
            dlg.add(footer, BorderLayout.SOUTH);

            dlg.getRootPane().setDefaultButton(btnSaveDraft);
            StyledDialog.bindEscapeToClose(dlg);
            dlg.pack();
            StyledDialog.configureModalSize(dlg, this, 980, 620);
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
            searchPurchaseOrders();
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
            searchPurchaseOrders();
        });
    }

    private void openStockMovementsDialog() {
        DefaultTableModel m = new DefaultTableModel(
                new Object[]{"Thời gian", "SKU", "Sản phẩm", "Màu/Size", "Loại biến động", "Thay đổi", "Tồn sau GD", "Mã chứng từ", "Người thực hiện"}, 0
        ) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable tbl = new JTable(m);
        UiUtils.styleTable(tbl);

        final PaginationBar[] ledgerPager = new PaginationBar[1];
        Runnable loadPage = () -> {
            int p = ledgerPager[0].getCurrentPage();
            int s = ledgerPager[0].getPageSize();
            AsyncTask.run(this, () -> context.getPurchaseOrderService().searchStockMovements(null, null, null, null, p, s),
                    (PageResult<StockMovement> pageRes) -> {
                        ledgerPager[0].update(pageRes.page(), pageRes.totalElements());
                        m.setRowCount(0);
                        for (StockMovement sm : pageRes.items()) {
                            m.addRow(new Object[]{
                                    UiUtils.formatDateTime(sm.createdAt()), sm.sku(), sm.productName(),
                                    sm.color() + "/" + sm.size(), sm.movementType().name(),
                                    (sm.quantityChange() > 0 ? "+" : "") + sm.quantityChange(),
                                    sm.balanceAfter(), sm.referenceCode(), sm.createdByName()
                            });
                        }
                    });
        };
        ledgerPager[0] = new PaginationBar(15, loadPage);

        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBackground(Color.WHITE);
        JScrollPane sp = new JScrollPane(tbl);
        sp.setBorder(BorderFactory.createLineBorder(ThemeManager.BORDER_LIGHT, 1, true));
        sp.getViewport().setBackground(Color.WHITE);
        wrapper.add(sp, BorderLayout.CENTER);
        wrapper.add(ledgerPager[0], BorderLayout.SOUTH);

        loadPage.run();
        StyledDialog.showViewer(this, "Thẻ kho — Lịch sử biến động tồn kho", wrapper, 1020, 600);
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
