package com.loopy.shoestore.ui.inventory;

import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.domain.Role;
import com.loopy.shoestore.domain.Supplier;
import com.loopy.shoestore.ui.common.AsyncTask;
import com.loopy.shoestore.ui.common.StyledDialog;
import com.loopy.shoestore.ui.common.UiUtils;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JCheckBox;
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
 * Clean White-Card Supplier directory with search, Sky-Blue modals, and Excel export.
 */
public class SupplierPanel extends JPanel {

    private final AppContext context;

    private final JTextField txtSearch = UiUtils.searchField("Tìm theo mã NCC, tên, SĐT...");
    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{"Mã NCC", "Tên nhà cung cấp", "Số điện thoại", "Địa chỉ", "Trạng thái"}, 0
    ) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable table = new JTable(model);
    private List<Supplier> displayed = List.of();

    public SupplierPanel(AppContext context) {
        this.context = context;
        UiUtils.applyCanvasBackground(this);
        setLayout(new MigLayout("insets 16, gap 14, fill", "[grow]", "[][grow]"));
        initUi();
    }

    private void initUi() {
        Role role = context.getSessionContext().getCurrentUser().map(u -> u.role()).orElse(Role.SALES_STAFF);
        boolean canEdit = role == Role.ADMIN || role == Role.WAREHOUSE_STAFF;

        JPanel toolbar = UiUtils.createToolbarCard();
        JPanel leftActions = new JPanel(new MigLayout("insets 0, gap 4", "[][][]"));
        leftActions.setOpaque(false);

        JButton btnAdd = UiUtils.toolbarActionButton("Thêm", "act-add");
        btnAdd.setEnabled(canEdit);
        btnAdd.addActionListener(e -> openEditDialog(null));

        JButton btnEdit = UiUtils.toolbarActionButton("Sửa", "act-edit");
        btnEdit.setEnabled(canEdit);
        btnEdit.addActionListener(e -> {
            int r = table.getSelectedRow();
            if (r >= 0 && r < displayed.size()) openEditDialog(displayed.get(r));
            else JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 nhà cung cấp để sửa.", "Thông báo", JOptionPane.WARNING_MESSAGE);
        });

        JButton btnExport = UiUtils.toolbarActionButton("Xuất Excel", "act-excel-export");
        btnExport.addActionListener(e -> exportExcel());

        leftActions.add(btnAdd);
        leftActions.add(btnEdit);
        leftActions.add(btnExport);

        JPanel rightSearch = new JPanel(new MigLayout("insets 0, gap 8, fillx", "[grow][]"));
        rightSearch.setOpaque(false);
        txtSearch.addActionListener(e -> refreshData());
        JButton btnRefresh = UiUtils.refreshButton();
        btnRefresh.addActionListener(e -> {
            txtSearch.setText("");
            refreshData();
        });
        rightSearch.add(txtSearch, "w 220:300:, growx, h 38!");
        rightSearch.add(btnRefresh, "h 38!");

        toolbar.add(leftActions);
        toolbar.add(new JLabel(), "growx");
        toolbar.add(rightSearch, "growx");
        add(toolbar, "growx, wrap");

        if (canEdit) {
            UiUtils.onDoubleClick(table, () -> {
                int r = table.getSelectedRow();
                if (r >= 0 && r < displayed.size()) openEditDialog(displayed.get(r));
            });
        }
        add(UiUtils.wrapTableInCard(table), "grow");
    }

    public void refreshData() {
        AsyncTask.run(this, () -> context.getSupplierService().searchSuppliers(txtSearch.getText(), false, 0, 200).items(),
                list -> {
                    displayed = list;
                    model.setRowCount(0);
                    for (Supplier s : list) {
                        model.addRow(new Object[]{s.code(), s.name(), s.phone(), s.address(), s.active() ? "Hoạt động" : "Ngừng"});
                    }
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
