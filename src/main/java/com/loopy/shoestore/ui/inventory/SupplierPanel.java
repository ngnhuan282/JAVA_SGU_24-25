package com.loopy.shoestore.ui.inventory;

import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.domain.Supplier;
import com.loopy.shoestore.ui.common.AsyncTask;
import com.loopy.shoestore.ui.common.PaginationBar;
import com.loopy.shoestore.ui.common.StyledDialog;
import com.loopy.shoestore.ui.common.UiUtils;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Full-CRUD Supplier directory with dynamic RBAC, Status filter dropdown, search, and Excel export.
 */
public class SupplierPanel extends JPanel {

    private final AppContext context;

    private final JComboBox<String> cboStatus = UiUtils.styleFilterCombo(new JComboBox<>(
            new String[]{"Tất cả trạng thái", "Hoạt động", "Ngừng"}
    ));
    private final JTextField txtSearch = UiUtils.searchField("Tìm theo mã NCC, tên, SĐT...");
    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{"Mã NCC", "Tên nhà cung cấp", "Số điện thoại", "Địa chỉ", "Trạng thái"}, 0
    ) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable table = new JTable(model);
    private final PaginationBar paginationBar = new PaginationBar(15, this::refreshData);
    private List<Supplier> displayed = List.of();
    private boolean suppressFilterEvents = false;

    public SupplierPanel(AppContext context) {
        this.context = context;
        UiUtils.applyCanvasBackground(this);
        setLayout(new MigLayout("insets 16, gap 14, fill", "[grow]", "[][grow]"));
        initUi();
    }

    private void initUi() {
        SessionContext sc = context.getSessionContext();
        boolean canCreate = sc.hasPermission(AppModule.SUPPLIER, PermissionAction.CREATE);
        boolean canUpdate = sc.hasPermission(AppModule.SUPPLIER, PermissionAction.UPDATE);
        boolean canDelete = sc.hasPermission(AppModule.SUPPLIER, PermissionAction.DELETE);

        JPanel toolbar = UiUtils.createToolbarCard();
        JPanel leftActions = new JPanel(new MigLayout("insets 0, gap 4", "[][][][]"));
        leftActions.setOpaque(false);

        JButton btnAdd = UiUtils.toolbarActionButton("Thêm", "act-add");
        btnAdd.setEnabled(canCreate);
        btnAdd.addActionListener(e -> openEditDialog(null));

        JButton btnEdit = UiUtils.toolbarActionButton("Sửa", "act-edit");
        btnEdit.setEnabled(canUpdate);
        btnEdit.addActionListener(e -> {
            int r = table.getSelectedRow();
            if (r >= 0 && r < displayed.size()) openEditDialog(displayed.get(r));
            else JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 nhà cung cấp để sửa.", "Thông báo", JOptionPane.WARNING_MESSAGE);
        });

        JButton btnDelete = UiUtils.toolbarActionButton("Xóa", "act-delete");
        btnDelete.setEnabled(canDelete);
        btnDelete.addActionListener(e -> deleteSelectedSupplier());

        JButton btnExport = UiUtils.toolbarActionButton("Xuất Excel", "act-excel-export");
        btnExport.addActionListener(e -> exportExcel());

        leftActions.add(btnAdd);
        leftActions.add(btnEdit);
        leftActions.add(btnDelete);
        leftActions.add(btnExport);

        JPanel rightSearch = new JPanel(new MigLayout("insets 0, gap 8, fillx", "[][grow][]"));
        rightSearch.setOpaque(false);
        cboStatus.addActionListener(e -> { if (!suppressFilterEvents) { paginationBar.resetToFirstPage(); refreshData(); } });
        txtSearch.addActionListener(e -> { paginationBar.resetToFirstPage(); refreshData(); });
        JButton btnRefresh = UiUtils.refreshButton();
        btnRefresh.addActionListener(e -> {
            suppressFilterEvents = true;
            txtSearch.setText("");
            cboStatus.setSelectedIndex(0);
            suppressFilterEvents = false;
            paginationBar.resetToFirstPage();
            refreshData();
        });
        rightSearch.add(cboStatus, "w 150!, h 38!");
        rightSearch.add(txtSearch, "w 200:260:, growx, h 38!");
        rightSearch.add(btnRefresh, "h 38!");

        toolbar.add(leftActions);
        toolbar.add(new JLabel(), "growx");
        toolbar.add(rightSearch, "growx");
        add(toolbar, "growx, wrap");

        if (canUpdate) {
            UiUtils.onDoubleClick(table, () -> {
                int r = table.getSelectedRow();
                if (r >= 0 && r < displayed.size()) openEditDialog(displayed.get(r));
            });
        }
        add(UiUtils.wrapTableInCard(table, null, paginationBar), "grow");
    }

    public void refreshData() {
        int statusIdx = cboStatus.getSelectedIndex();
        int reqPage = paginationBar.getCurrentPage();
        int reqSize = paginationBar.getPageSize();

        AsyncTask.run(this, () -> {
            if (statusIdx == 2) {
                List<Supplier> inactive = context.getSupplierService()
                        .searchSuppliers(txtSearch.getText(), false, 0, 5000).items()
                        .stream().filter(s -> !s.active()).toList();
                return new Object[]{inactive, -1L};
            }
            PageResult<Supplier> pageRes = context.getSupplierService()
                    .searchSuppliers(txtSearch.getText(), statusIdx == 1, reqPage, reqSize);
            return new Object[]{pageRes.items(), pageRes.totalElements()};
        }, res -> {
            @SuppressWarnings("unchecked")
            List<Supplier> items = (List<Supplier>) res[0];
            long total = (Long) res[1];
            if (total < 0) {
                displayed = paginationBar.sliceList(items);
            } else {
                displayed = items;
                paginationBar.update(reqPage, total);
            }
            model.setRowCount(0);
            for (Supplier s : displayed) {
                model.addRow(new Object[]{s.code(), s.name(), s.phone(), s.address(), s.active() ? "Hoạt động" : "Ngừng"});
            }
        });
    }

    private void deleteSelectedSupplier() {
        int r = table.getSelectedRow();
        if (r < 0 || r >= displayed.size()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 nhà cung cấp để xóa.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Supplier s = displayed.get(r);
        int confirm = JOptionPane.showConfirmDialog(
                this,
                "Bạn có chắc muốn xóa nhà cung cấp '" + s.code() + " — " + s.name() + "'?\n"
                        + "(Nếu đã có phiếu nhập kho liên quan, hệ thống sẽ chuyển sang trạng thái Ngừng hợp tác.)",
                "Xác nhận xóa nhà cung cấp",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        );
        if (confirm != JOptionPane.YES_OPTION) return;

        AsyncTask.run(this, () -> context.getSupplierService().deleteSupplier(s.id()), hardDeleted -> {
            String msg = hardDeleted
                    ? "Đã xóa nhà cung cấp '" + s.name() + "' thành công."
                    : "Nhà cung cấp '" + s.name() + "' đã có lịch sử nhập kho nên đã chuyển sang Ngừng hợp tác.";
            JOptionPane.showMessageDialog(this, msg, "Thành công", JOptionPane.INFORMATION_MESSAGE);
            refreshData();
        });
    }

    private void openEditDialog(Supplier existing) {
        JTextField txtName = new JTextField(existing != null ? existing.name() : "");
        JTextField txtPhone = new JTextField(existing != null ? existing.phone() : "");
        JTextField txtAddr = new JTextField(existing != null && existing.address() != null ? existing.address() : "");
        JCheckBox chkActive = new JCheckBox("Đang hợp tác", existing == null || existing.active());
        chkActive.setOpaque(false);

        JPanel form = new JPanel(new MigLayout("insets 0, gap 14, wrap 2, fillx", "[grow, fill][grow, fill]"));
        form.add(StyledDialog.fieldGroup("Tên nhà cung cấp *", txtName), "span 2");
        form.add(StyledDialog.fieldGroup("Số điện thoại *", txtPhone));
        form.add(StyledDialog.fieldGroup("Địa chỉ", txtAddr));
        if (existing != null) {
            form.add(StyledDialog.fieldGroup("Trạng thái", chkActive), "span 2");
        }

        String title = existing == null ? "Thêm nhà cung cấp mới" : "Cập nhật nhà cung cấp " + existing.code();
        if (!StyledDialog.showConfirmForm(this, title, form, "Lưu thông tin", "Huỷ bỏ", 560)) {
            return;
        }
        AsyncTask.runVoid(this, () -> {
            if (existing == null) {
                context.getSupplierService().createSupplier(null, txtName.getText(), txtPhone.getText(), txtAddr.getText());
            } else {
                context.getSupplierService().updateSupplier(existing.id(), txtName.getText(), txtPhone.getText(), txtAddr.getText(), chkActive.isSelected());
            }
        }, () -> {
            JOptionPane.showMessageDialog(this, "Lưu nhà cung cấp thành công!", "Thành công", JOptionPane.INFORMATION_MESSAGE);
            refreshData();
        });
    }

    private void exportExcel() {
        Path out = UiUtils.chooseSaveFile(this, "DanhSachNhaCungCap.xlsx", "Excel Workbook (*.xlsx)", "xlsx");
        if (out == null) return;
        List<String> headers = List.of("Mã NCC", "Tên nhà cung cấp", "SĐT", "Địa chỉ");
        List<List<Object>> rows = new ArrayList<>();
        for (Supplier s : displayed) {
            rows.add(List.of(s.code(), s.name(), s.phone(), s.address() != null ? s.address() : ""));
        }
        AsyncTask.runVoid(this,
                () -> context.getExcelService().exportTable("NhaCungCap", headers, rows, out),
                () -> UiUtils.openFileInDesktop(this, out));
    }
}
