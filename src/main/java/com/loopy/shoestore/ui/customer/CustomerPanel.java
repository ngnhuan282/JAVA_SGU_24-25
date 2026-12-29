package com.loopy.shoestore.ui.customer;

import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.domain.Customer;
import com.loopy.shoestore.domain.Order;
import com.loopy.shoestore.domain.Role;
import com.loopy.shoestore.ui.common.AsyncTask;
import com.loopy.shoestore.ui.common.StyledDialog;
import com.loopy.shoestore.ui.common.UiUtils;
import com.loopy.shoestore.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;
import java.awt.Color;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Clean White-Card Customer directory, loyalty tier viewer, and purchase history dialog.
 */
public class CustomerPanel extends JPanel {

    private final AppContext context;

    private final JTextField txtSearch = UiUtils.searchField("Tìm theo mã KH, họ tên, SĐT...");
    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{"Mã KH", "Họ và tên", "Số điện thoại", "Địa chỉ", "Điểm tích lũy", "Hạng", "Trạng thái"}, 0
    ) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable table = new JTable(model);
    private List<Customer> displayed = List.of();

    public CustomerPanel(AppContext context) {
        this.context = context;
        UiUtils.applyCanvasBackground(this);
        setLayout(new MigLayout("insets 16, gap 14, fill", "[grow]", "[][grow]"));
        initUi();
    }

    private void initUi() {
        Role role = context.getSessionContext().getCurrentUser().map(u -> u.role()).orElse(Role.WAREHOUSE_STAFF);
        boolean canEdit = role == Role.ADMIN || role == Role.SALES_STAFF;

        JPanel toolbar = UiUtils.createToolbarCard();
        JPanel leftActions = new JPanel(new MigLayout("insets 0, gap 4", "[][][][]"));
        leftActions.setOpaque(false);

        JButton btnAdd = UiUtils.toolbarActionButton("Thêm", "act-add");
        btnAdd.setEnabled(canEdit);
        btnAdd.addActionListener(e -> openEditDialog(null));

        JButton btnEdit = UiUtils.toolbarActionButton("Sửa", "act-edit");
        btnEdit.setEnabled(canEdit);
        btnEdit.addActionListener(e -> {
            int r = table.getSelectedRow();
            if (r >= 0 && r < displayed.size()) openEditDialog(displayed.get(r));
            else JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 khách hàng để sửa.", "Thông báo", JOptionPane.WARNING_MESSAGE);
        });

        JButton btnHistory = UiUtils.toolbarActionButton("Lịch sử", "act-detail");
        btnHistory.addActionListener(e -> openPurchaseHistory());

        JButton btnExport = UiUtils.toolbarActionButton("Xuất Excel", "act-excel-export");
        btnExport.addActionListener(e -> exportExcel());

        leftActions.add(btnAdd);
        leftActions.add(btnEdit);
        leftActions.add(btnHistory);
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
        AsyncTask.run(this, () -> context.getCustomerService().searchCustomers(txtSearch.getText(), null, false, 0, 200).items(),
                list -> {
                    displayed = list;
                    model.setRowCount(0);
                    for (Customer c : list) {
                        model.addRow(new Object[]{
                                c.code(), c.fullName(), c.phone(), c.address(),
                                c.loyaltyPoints(), c.tier().getDisplayName(),
                                c.active() ? "Hoạt động" : "Ngừng"
                        });
                    }
                });
    }

    private void openEditDialog(Customer existing) {
        JTextField txtName = new JTextField(existing != null ? existing.fullName() : "");
        JTextField txtPhone = new JTextField(existing != null ? existing.phone() : "");
        JTextField txtAddr = new JTextField(existing != null && existing.address() != null ? existing.address() : "");
        JCheckBox chkActive = new JCheckBox("Hoạt động", existing == null || existing.active());
        chkActive.setOpaque(false);

        JPanel form = new JPanel(new MigLayout("insets 0, gap 14, wrap 2, fillx", "[grow, fill][grow, fill]"));
        form.add(StyledDialog.fieldGroup("Họ và tên *", txtName));
        form.add(StyledDialog.fieldGroup("Số điện thoại *", txtPhone));
        form.add(StyledDialog.fieldGroup("Địa chỉ", txtAddr), "span 2");
        if (existing != null) {
            form.add(StyledDialog.fieldGroup("Trạng thái", chkActive), "span 2");
        }

        String title = existing == null ? "Thêm khách hàng mới" : "Cập nhật khách hàng " + existing.code();
        if (!StyledDialog.showConfirmForm(this, title, form, "Lưu khách hàng", "Huỷ bỏ", 560)) {
            return;
        }

        AsyncTask.runVoid(this, () -> {
            if (existing == null) {
                context.getCustomerService().createCustomer(null, txtName.getText(), txtPhone.getText(), txtAddr.getText());
            } else {
                context.getCustomerService().updateCustomer(existing.id(), txtName.getText(), txtPhone.getText(), txtAddr.getText(), chkActive.isSelected());
            }
        }, () -> {
            JOptionPane.showMessageDialog(this, "Lưu thông tin khách hàng thành công!", "Thành công", JOptionPane.INFORMATION_MESSAGE);
            refreshData();
        });
    }

    private void openPurchaseHistory() {
        int row = table.getSelectedRow();
        if (row < 0 || row >= displayed.size()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 khách hàng để xem lịch sử.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Customer c = displayed.get(row);
        AsyncTask.run(this, () -> context.getOrderService().listOrdersByCustomer(c.id()), orders -> {
            DefaultTableModel m = new DefaultTableModel(new Object[]{"Mã HĐ", "Ngày mua", "Thanh toán", "Tổng tiền", "Trạng thái"}, 0) {
                @Override public boolean isCellEditable(int r, int col) { return false; }
            };
            for (Order o : orders) {
                m.addRow(new Object[]{o.orderCode(), UiUtils.formatDateTime(o.createdAt()),
                        o.paymentMethod().getDisplayName(), UiUtils.formatVnd(o.totalAmount()), o.status().name()});
            }
            JTable tbl = new JTable(m);
            UiUtils.styleTable(tbl);
            JScrollPane sp = new JScrollPane(tbl);
            sp.setBorder(BorderFactory.createLineBorder(ThemeManager.BORDER_LIGHT, 1, true));
            sp.getViewport().setBackground(Color.WHITE);
            StyledDialog.showViewer(
                    this,
                    "Lịch sử mua hàng — " + c.fullName() + " (" + c.tier().getDisplayName() + ", " + c.loyaltyPoints() + " điểm)",
                    sp, 720, 440
            );
        });
    }

    private void exportExcel() {
        Path out = UiUtils.chooseSaveFile(this, "DanhSachKhachHang.xlsx", "Excel Workbook (*.xlsx)", "xlsx");
        if (out == null) return;
        List<String> headers = List.of("Mã KH", "Họ và tên", "SĐT", "Địa chỉ", "Điểm tích lũy", "Hạng");
        List<List<Object>> rows = new ArrayList<>();
        for (Customer c : displayed) {
            rows.add(List.of(c.code(), c.fullName(), c.phone(), c.address() != null ? c.address() : "", c.loyaltyPoints(), c.tier().getDisplayName()));
        }
        AsyncTask.runVoid(this,
                () -> context.getExcelService().exportTable("KhachHang", headers, rows, out),
                () -> UiUtils.openFileInDesktop(this, out));
    }
}
