package com.loopy.shoestore.ui.promotion;

import com.github.lgooddatepicker.components.DatePicker;
import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.DiscountType;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.domain.Promotion;
import com.loopy.shoestore.domain.PromotionScope;
import com.loopy.shoestore.ui.common.AsyncTask;
import com.loopy.shoestore.ui.common.PaginationBar;
import com.loopy.shoestore.ui.common.StyledDialog;
import com.loopy.shoestore.ui.common.UiUtils;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableModel;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Full-CRUD Promotion & Voucher manager with dynamic RBAC, Scope & Status filter dropdowns, and search.
 */
public class PromotionPanel extends JPanel {

    private final AppContext context;

    private final JComboBox<Object> cboScopeFilter = UiUtils.styleFilterCombo(new JComboBox<>(
            new Object[]{"Tất cả phạm vi", PromotionScope.PRODUCT, PromotionScope.ORDER}
    ));
    private final JComboBox<String> cboStatusFilter = UiUtils.styleFilterCombo(new JComboBox<>(
            new String[]{"Tất cả trạng thái", "Đang bật", "Đã tắt"}
    ));
    private final JTextField txtSearch = UiUtils.searchField("Tìm theo mã hoặc tên chương trình...");

    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{"Mã khuyến mãi", "Tên chương trình", "Phạm vi", "Loại giảm", "Giá trị", "Đơn tối thiểu", "Đã dùng / Giới hạn", "Hiệu lực", "Trạng thái"}, 0
    ) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable table = new JTable(model);
    private final PaginationBar paginationBar = new PaginationBar(15, this::renderPage);
    private List<Promotion> allFiltered = List.of();
    private List<Promotion> displayed = List.of();
    private boolean suppressFilterEvents = false;

    public PromotionPanel(AppContext context) {
        this.context = context;
        UiUtils.applyCanvasBackground(this);
        setLayout(new MigLayout("insets 16, gap 14, fill", "[grow]", "[][grow]"));
        initUi();
    }

    private void initUi() {
        SessionContext sc = context.getSessionContext();
        boolean canCreate = sc.hasPermission(AppModule.PROMOTION, PermissionAction.CREATE);
        boolean canUpdate = sc.hasPermission(AppModule.PROMOTION, PermissionAction.UPDATE);
        boolean canDelete = sc.hasPermission(AppModule.PROMOTION, PermissionAction.DELETE);

        JPanel toolbar = UiUtils.createToolbarCard();
        JPanel leftActions = new JPanel(new MigLayout("insets 0, gap 4", "[][][][]"));
        leftActions.setOpaque(false);

        JButton btnCreate = UiUtils.toolbarActionButton("Thêm", "act-add");
        btnCreate.setEnabled(canCreate);
        btnCreate.addActionListener(e -> openPromotionDialog(null));

        JButton btnEdit = UiUtils.toolbarActionButton("Sửa", "act-edit");
        btnEdit.setEnabled(canUpdate);
        btnEdit.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row >= 0 && row < displayed.size()) openPromotionDialog(displayed.get(row));
            else JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 chương trình khuyến mãi để sửa.", "Thông báo", JOptionPane.WARNING_MESSAGE);
        });

        JButton btnDelete = UiUtils.toolbarActionButton("Xóa", "act-delete");
        btnDelete.setEnabled(canDelete);
        btnDelete.addActionListener(e -> deleteSelected());

        JButton btnToggle = UiUtils.toolbarActionButton("Bật / Tắt", "act-check");
        btnToggle.setEnabled(canUpdate);
        btnToggle.addActionListener(e -> toggleSelected());

        leftActions.add(btnCreate);
        leftActions.add(btnEdit);
        leftActions.add(btnDelete);
        leftActions.add(btnToggle);

        JPanel rightFilters = new JPanel(new MigLayout("insets 0, gap 8, fillx", "[][][grow][]"));
        rightFilters.setOpaque(false);
        cboScopeFilter.addActionListener(e -> { if (!suppressFilterEvents) { paginationBar.resetToFirstPage(); refreshData(); } });
        cboStatusFilter.addActionListener(e -> { if (!suppressFilterEvents) { paginationBar.resetToFirstPage(); refreshData(); } });
        txtSearch.addActionListener(e -> { paginationBar.resetToFirstPage(); refreshData(); });

        JButton btnRefresh = UiUtils.refreshButton();
        btnRefresh.addActionListener(e -> {
            suppressFilterEvents = true;
            txtSearch.setText("");
            cboScopeFilter.setSelectedIndex(0);
            cboStatusFilter.setSelectedIndex(0);
            suppressFilterEvents = false;
            paginationBar.resetToFirstPage();
            refreshData();
        });

        rightFilters.add(cboScopeFilter, "w 135!, h 38!");
        rightFilters.add(cboStatusFilter, "w 140!, h 38!");
        rightFilters.add(txtSearch, "w 170:230:, growx, h 38!");
        rightFilters.add(btnRefresh, "h 38!");

        toolbar.add(leftActions);
        toolbar.add(new JLabel(), "growx");
        toolbar.add(rightFilters, "growx");
        add(toolbar, "growx, wrap");

        if (canUpdate) {
            UiUtils.onDoubleClick(table, () -> {
                int row = table.getSelectedRow();
                if (row >= 0 && row < displayed.size()) openPromotionDialog(displayed.get(row));
            });
        }
        add(UiUtils.wrapTableInCard(table, "Danh sách chương trình khuyến mãi & Voucher (nhấp đúp dòng để Sửa)", paginationBar), "grow");
    }

    public void refreshData() {
        PromotionScope scope = cboScopeFilter.getSelectedItem() instanceof PromotionScope ps ? ps : null;
        int statusIdx = cboStatusFilter.getSelectedIndex();

        AsyncTask.run(this, () -> {
            List<Promotion> list = context.getPromotionService()
                    .searchPromotions(txtSearch.getText(), scope, statusIdx == 1);
            if (statusIdx == 2) {
                return list.stream().filter(p -> !p.active()).toList();
            }
            return list;
        }, list -> {
            allFiltered = list;
            renderPage();
        });
    }

    private void renderPage() {
        displayed = paginationBar.sliceList(allFiltered);
        model.setRowCount(0);
        for (Promotion p : displayed) {
            String valueStr = p.discountType() == DiscountType.PERCENT
                    ? p.discountValue().stripTrailingZeros().toPlainString() + "%"
                    : UiUtils.formatVnd(p.discountValue());
            String limitStr = p.usedCount() + " / " + (p.usageLimit() != null ? p.usageLimit() : "∞");
            String window = p.startDate().toLocalDate() + " → " + p.endDate().toLocalDate();
            model.addRow(new Object[]{
                    p.code(), p.name(), p.scope().name(), p.discountType().name(), valueStr,
                    UiUtils.formatVnd(p.minOrderAmount()), limitStr, window,
                    p.active() ? "Đang bật" : "Đã tắt"
            });
        }
    }

    private void deleteSelected() {
        int row = table.getSelectedRow();
        if (row < 0 || row >= displayed.size()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 chương trình khuyến mãi để xóa.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Promotion p = displayed.get(row);
        int confirm = JOptionPane.showConfirmDialog(
                this,
                "Bạn có chắc muốn xóa chương trình '" + p.code() + " — " + p.name() + "'?\n"
                        + "(Nếu mã đã được áp dụng trong hóa đơn, hệ thống sẽ tự tắt hiệu lực thay vì xóa cứng.)",
                "Xác nhận xóa khuyến mãi",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        );
        if (confirm != JOptionPane.YES_OPTION) return;

        AsyncTask.run(this, () -> context.getPromotionService().deletePromotion(p.id()), hardDeleted -> {
            String msg = hardDeleted
                    ? "Đã xóa chương trình khuyến mãi '" + p.code() + "'."
                    : "Chương trình '" + p.code() + "' đã gắn với hóa đơn nên đã được chuyển sang trạng thái Đã tắt.";
            JOptionPane.showMessageDialog(this, msg, "Thành công", JOptionPane.INFORMATION_MESSAGE);
            refreshData();
        });
    }

    private void openPromotionDialog(Promotion existing) {
        AsyncTask.run(this, () -> context.getCatalogService().searchProducts(null, null, null, true, 0, 200).items(), products -> {
            JTextField txtCode = new JTextField(existing != null ? existing.code() : "");
            txtCode.setEditable(existing == null);
            JTextField txtName = new JTextField(existing != null ? existing.name() : "");
            JComboBox<PromotionScope> cboScope = UiUtils.styleFilterCombo(new JComboBox<>(PromotionScope.values()));
            JComboBox<DiscountType> cboType = UiUtils.styleFilterCombo(new JComboBox<>(DiscountType.values()));
            JTextField txtValue = new JTextField(existing != null ? existing.discountValue().stripTrailingZeros().toPlainString() : "10");
            JTextField txtMinOrder = new JTextField(existing != null ? existing.minOrderAmount().toBigInteger().toString() : "0");
            JTextField txtMaxCap = new JTextField(existing != null && existing.maxDiscountAmount() != null
                    ? existing.maxDiscountAmount().toBigInteger().toString() : "");
            JTextField txtLimit = new JTextField(existing != null && existing.usageLimit() != null
                    ? existing.usageLimit().toString() : "");
            DatePicker dpStart = UiUtils.createDatePicker(LocalDate.now());
            DatePicker dpEnd = UiUtils.createDatePicker(LocalDate.now().plusMonths(1));
            JCheckBox chkActive = new JCheckBox("Đang áp dụng", existing == null || existing.active());
            chkActive.setOpaque(false);

            if (existing != null) {
                cboScope.setSelectedItem(existing.scope());
                cboType.setSelectedItem(existing.discountType());
                dpStart.setDate(existing.startDate().toLocalDate());
                dpEnd.setDate(existing.endDate().toLocalDate());
            } else {
                dpStart.setDate(LocalDate.now());
                dpEnd.setDate(LocalDate.now().plusMonths(1));
            }

            JList<String> productList = new JList<>(products.stream().map(p -> p.code() + " — " + p.name()).toArray(String[]::new));
            productList.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
            if (existing != null && existing.productIds() != null && !existing.productIds().isEmpty()) {
                List<Integer> selectedIdx = new ArrayList<>();
                for (int i = 0; i < products.size(); i++) {
                    if (existing.productIds().contains(products.get(i).id())) {
                        selectedIdx.add(i);
                    }
                }
                productList.setSelectedIndices(selectedIdx.stream().mapToInt(Integer::intValue).toArray());
            }
            JScrollPane prodScroll = new JScrollPane(productList);

            JPanel form = new JPanel(new MigLayout("insets 0, gap 14 12, wrap 2, fillx", "[grow, fill][grow, fill]"));
            form.add(StyledDialog.fieldGroup("Mã khuyến mãi / Voucher *", txtCode));
            form.add(StyledDialog.fieldGroup("Tên chương trình *", txtName));
            form.add(StyledDialog.fieldGroup("Phạm vi áp dụng", cboScope));
            form.add(StyledDialog.fieldGroup("Loại giảm giá", cboType));
            form.add(StyledDialog.fieldGroup("Giá trị (% hoặc VNĐ) *", txtValue));
            form.add(StyledDialog.fieldGroup("Đơn tối thiểu (VNĐ)", txtMinOrder));
            form.add(StyledDialog.fieldGroup("Giảm tối đa (tùy chọn)", txtMaxCap));
            form.add(StyledDialog.fieldGroup("Giới hạn lượt dùng", txtLimit));
            form.add(StyledDialog.fieldGroup("Ngày bắt đầu", dpStart));
            form.add(StyledDialog.fieldGroup("Ngày kết thúc", dpEnd));
            form.add(StyledDialog.fieldGroup("Sản phẩm áp dụng (nếu phạm vi PRODUCT)", prodScroll), "span 2, h 96!");
            if (existing != null) {
                form.add(StyledDialog.fieldGroup("Trạng thái", chkActive), "span 2");
            }

            String title = existing == null ? "Thêm khuyến mãi / Voucher mới" : "Cập nhật khuyến mãi " + existing.code();
            String confirmLabel = existing == null ? "Tạo khuyến mãi" : "Lưu thay đổi";
            if (!StyledDialog.showConfirmForm(this, title, form, confirmLabel, "Huỷ bỏ", 680)) {
                return;
            }
            try {
                PromotionScope scope = (PromotionScope) cboScope.getSelectedItem();
                DiscountType type = (DiscountType) cboType.getSelectedItem();
                BigDecimal val = UiUtils.parseMoneyField(txtValue.getText(), "Giá trị giảm");
                BigDecimal minOrder = txtMinOrder.getText().isBlank() ? BigDecimal.ZERO : UiUtils.parseMoneyField(txtMinOrder.getText(), "Đơn tối thiểu");
                BigDecimal maxCap = txtMaxCap.getText().isBlank() ? null : UiUtils.parseMoneyField(txtMaxCap.getText(), "Giảm tối đa");
                Integer limit = txtLimit.getText().isBlank() ? null : Integer.parseInt(txtLimit.getText().trim());
                List<Long> targetProductIds = java.util.Arrays.stream(productList.getSelectedIndices())
                        .mapToObj(idx -> products.get(idx).id()).toList();

                AsyncTask.runVoid(this, () -> {
                    if (existing == null) {
                        context.getPromotionService().createPromotion(
                                txtCode.getText(), txtName.getText(), scope, type, val, minOrder, maxCap, limit,
                                dpStart.getDate().atStartOfDay(), dpEnd.getDate().atTime(LocalTime.MAX), targetProductIds
                        );
                    } else {
                        context.getPromotionService().updatePromotion(
                                existing.id(), txtName.getText(), scope, type, val, minOrder, maxCap, limit,
                                dpStart.getDate().atStartOfDay(), dpEnd.getDate().atTime(LocalTime.MAX),
                                chkActive.isSelected(), targetProductIds
                        );
                    }
                }, () -> {
                    JOptionPane.showMessageDialog(this, "Lưu chương trình khuyến mãi thành công!", "Thành công", JOptionPane.INFORMATION_MESSAGE);
                    refreshData();
                });
            } catch (Exception ex) {
                AsyncTask.handleError(this, ex);
            }
        });
    }

    private void toggleSelected() {
        int row = table.getSelectedRow();
        if (row < 0 || row >= displayed.size()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 chương trình khuyến mãi để bật / tắt.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Promotion p = displayed.get(row);
        AsyncTask.run(this, () -> context.getPromotionService().updatePromotion(
                p.id(), p.name(), p.scope(), p.discountType(), p.discountValue(),
                p.minOrderAmount(), p.maxDiscountAmount(), p.usageLimit(),
                p.startDate(), p.endDate(), !p.active(), p.productIds()
        ), updated -> refreshData());
    }
}
