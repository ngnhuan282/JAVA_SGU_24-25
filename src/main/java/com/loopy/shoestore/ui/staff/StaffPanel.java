package com.loopy.shoestore.ui.staff;

import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.domain.Account;
import com.loopy.shoestore.domain.Employee;
import com.loopy.shoestore.domain.Role;
import com.loopy.shoestore.ui.common.AsyncTask;
import com.loopy.shoestore.ui.common.StyledDialog;
import com.loopy.shoestore.ui.common.UiUtils;
import com.loopy.shoestore.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;
import java.awt.Font;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Clean White-Card Employee & Account RBAC Management panel (with brute-force unlock & password reset).
 */
public class StaffPanel extends JPanel {

    private final AppContext context;

    private final DefaultTableModel empModel = new DefaultTableModel(
            new Object[]{"Mã NV", "Họ và tên", "SĐT", "Email", "Lương cơ bản", "Trạng thái"}, 0
    ) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable tblEmp = new JTable(empModel);
    private List<Employee> displayedEmployees = List.of();

    private final DefaultTableModel accModel = new DefaultTableModel(
            new Object[]{"Username", "Nhân viên", "Vai trò", "Sai MK", "Khóa đến", "Đăng nhập cuối", "Trạng thái"}, 0
    ) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable tblAcc = new JTable(accModel);
    private List<Account> displayedAccounts = List.of();

    public StaffPanel(AppContext context) {
        this.context = context;
        UiUtils.applyCanvasBackground(this);
        setLayout(new MigLayout("insets 16, gap 12, fill", "[grow]", "[grow]"));
        initUi();
    }

    private void initUi() {
        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(new Font("Segoe UI", Font.BOLD, 13));
        tabs.setBackground(ThemeManager.CANVAS_BG);

        // Tab 1: Employees
        JPanel empTab = new JPanel(new MigLayout("insets 14 0 0 0, gap 14, fill", "[grow]", "[][grow]"));
        UiUtils.applyCanvasBackground(empTab);

        JPanel empBar = UiUtils.createToolbarCard();
        JPanel empLeft = new JPanel(new MigLayout("insets 0, gap 4", "[][]"));
        empLeft.setOpaque(false);
        JButton btnAddEmp = UiUtils.toolbarActionButton("Thêm", "act-add");
        btnAddEmp.addActionListener(e -> openEmployeeDialog(null));
        JButton btnEditEmp = UiUtils.toolbarActionButton("Sửa", "act-edit");
        btnEditEmp.addActionListener(e -> {
            int r = tblEmp.getSelectedRow();
            if (r >= 0 && r < displayedEmployees.size()) openEmployeeDialog(displayedEmployees.get(r));
            else JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 nhân viên để sửa.", "Thông báo", JOptionPane.WARNING_MESSAGE);
        });
        empLeft.add(btnAddEmp);
        empLeft.add(btnEditEmp);
        JButton btnRefreshEmp = UiUtils.refreshButton();
        btnRefreshEmp.addActionListener(e -> refreshData());
        empBar.add(empLeft);
        empBar.add(new JLabel(), "growx");
        empBar.add(btnRefreshEmp, "h 38!");
        empTab.add(empBar, "growx, wrap");
        UiUtils.onDoubleClick(tblEmp, () -> {
            int r = tblEmp.getSelectedRow();
            if (r >= 0 && r < displayedEmployees.size()) openEmployeeDialog(displayedEmployees.get(r));
        });
        empTab.add(UiUtils.wrapTableInCard(tblEmp), "grow");
        tabs.addTab("  Hồ sơ Nhân viên  ", empTab);

        // Tab 2: Accounts & RBAC
        JPanel accTab = new JPanel(new MigLayout("insets 14 0 0 0, gap 14, fill", "[grow]", "[][grow]"));
        UiUtils.applyCanvasBackground(accTab);

        JPanel accBar = UiUtils.createToolbarCard();
        JPanel accLeft = new JPanel(new MigLayout("insets 0, gap 4", "[][][][]"));
        accLeft.setOpaque(false);
        JButton btnAddAcc = UiUtils.toolbarActionButton("Thêm", "act-add");
        btnAddAcc.addActionListener(e -> openCreateAccountDialog());
        JButton btnEditAcc = UiUtils.toolbarActionButton("Phân quyền", "act-edit");
        btnEditAcc.addActionListener(e -> openEditAccountDialog());
        JButton btnUnlock = UiUtils.toolbarActionButton("Mở khóa", "act-unlock");
        btnUnlock.addActionListener(e -> unlockSelectedAccount());
        JButton btnResetPw = UiUtils.toolbarActionButton("Đổi mật khẩu", "act-detail");
        btnResetPw.addActionListener(e -> resetSelectedPassword());
        accLeft.add(btnAddAcc);
        accLeft.add(btnEditAcc);
        accLeft.add(btnUnlock);
        accLeft.add(btnResetPw);

        JButton btnRefreshAcc = UiUtils.refreshButton();
        btnRefreshAcc.addActionListener(e -> refreshData());
        accBar.add(accLeft);
        accBar.add(new JLabel(), "growx");
        accBar.add(btnRefreshAcc, "h 38!");
        accTab.add(accBar, "growx, wrap");
        UiUtils.onDoubleClick(tblAcc, this::openEditAccountDialog);
        accTab.add(UiUtils.wrapTableInCard(tblAcc), "grow");
        tabs.addTab("  Tài khoản & Phân quyền (RBAC)  ", accTab);

        add(tabs, "grow");
    }

    public void refreshData() {
        AsyncTask.run(this, () -> {
            List<Employee> emps = context.getStaffService().searchEmployees(null, false);
            List<Account> accs = context.getStaffService().listAccounts();
            return new Object[]{emps, accs};
        }, res -> {
            @SuppressWarnings("unchecked")
            List<Employee> emps = (List<Employee>) res[0];
            @SuppressWarnings("unchecked")
            List<Account> accs = (List<Account>) res[1];
            displayedEmployees = emps;
            displayedAccounts = accs;

            empModel.setRowCount(0);
            for (Employee e : emps) {
                empModel.addRow(new Object[]{
                        e.code(), e.fullName(), e.phone(), e.email(),
                        UiUtils.formatVnd(e.baseSalary()), e.active() ? "Đang làm" : "Nghỉ việc"
                });
            }

            LocalDateTime now = LocalDateTime.now();
            accModel.setRowCount(0);
            for (Account a : accs) {
                String lockText = a.isLockedAt(now) ? UiUtils.formatDateTime(a.lockedUntil()) : "—";
                accModel.addRow(new Object[]{
                        a.username(),
                        a.employeeCode() + " — " + a.employeeFullName(),
                        a.role().getDisplayName(),
                        a.failedAttempts(),
                        lockText,
                        UiUtils.formatDateTime(a.lastLoginAt()),
                        a.active() ? "Hoạt động" : "Vô hiệu hóa"
                });
            }
        });
    }

    private void openEmployeeDialog(Employee existing) {
        JTextField txtName = new JTextField(existing != null ? existing.fullName() : "");
        JTextField txtPhone = new JTextField(existing != null ? existing.phone() : "");
        JTextField txtEmail = new JTextField(existing != null && existing.email() != null ? existing.email() : "");
        JTextField txtSalary = new JTextField(existing != null ? existing.baseSalary().toBigInteger().toString() : "12000000");
        JCheckBox chkActive = new JCheckBox("Đang làm việc", existing == null || existing.active());
        chkActive.setOpaque(false);

        JPanel form = new JPanel(new MigLayout("insets 0, gap 14, wrap 2, fillx", "[grow, fill][grow, fill]"));
        form.add(StyledDialog.fieldGroup("Họ và tên *", txtName));
        form.add(StyledDialog.fieldGroup("Số điện thoại *", txtPhone));
        form.add(StyledDialog.fieldGroup("Email", txtEmail));
        form.add(StyledDialog.fieldGroup("Lương cơ bản (VNĐ) *", txtSalary));
        if (existing != null) {
            form.add(StyledDialog.fieldGroup("Trạng thái", chkActive), "span 2");
        }

        String title = existing == null ? "Thêm nhân viên mới" : "Cập nhật nhân viên " + existing.code();
        if (!StyledDialog.showConfirmForm(this, title, form, "Lưu hồ sơ", "Huỷ bỏ", 580)) {
            return;
        }
        try {
            BigDecimal salary = UiUtils.parseMoneyField(txtSalary.getText(), "Lương cơ bản");
            AsyncTask.runVoid(this, () -> {
                if (existing == null) {
                    context.getStaffService().createEmployee(null, txtName.getText(), txtPhone.getText(), txtEmail.getText(), salary);
                } else {
                    context.getStaffService().updateEmployee(existing.id(), txtName.getText(), txtPhone.getText(), txtEmail.getText(), salary, chkActive.isSelected());
                }
            }, () -> {
                JOptionPane.showMessageDialog(this, "Lưu hồ sơ nhân viên thành công!", "Thành công", JOptionPane.INFORMATION_MESSAGE);
                refreshData();
            });
        } catch (Exception ex) {
            AsyncTask.handleError(this, ex);
        }
    }

    private void openCreateAccountDialog() {
        List<Employee> availableEmps = displayedEmployees.stream()
                .filter(e -> e.active() && displayedAccounts.stream().noneMatch(a -> a.employeeId() == e.id()))
                .toList();
        if (availableEmps.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Tất cả nhân viên đang làm việc đều đã có tài khoản.", "Thông báo", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        JComboBox<String> cboEmp = new JComboBox<>(availableEmps.stream().map(e -> e.code() + " — " + e.fullName()).toArray(String[]::new));
        JTextField txtUser = new JTextField();
        JPasswordField txtPass = new JPasswordField();
        JComboBox<Role> cboRole = new JComboBox<>(Role.values());

        JPanel form = new JPanel(new MigLayout("insets 0, gap 14, wrap 2, fillx", "[grow, fill][grow, fill]"));
        form.add(StyledDialog.fieldGroup("Nhân viên *", cboEmp), "span 2");
        form.add(StyledDialog.fieldGroup("Tên đăng nhập *", txtUser));
        form.add(StyledDialog.fieldGroup("Mật khẩu khởi tạo *", txtPass));
        form.add(StyledDialog.fieldGroup("Vai trò phân quyền *", cboRole), "span 2");

        if (!StyledDialog.showConfirmForm(this, "Cấp tài khoản đăng nhập", form, "Cấp tài khoản", "Huỷ bỏ", 540)) {
            return;
        }
        Employee emp = availableEmps.get(cboEmp.getSelectedIndex());
        AsyncTask.runVoid(this, () -> context.getStaffService().createAccount(
                emp.id(), txtUser.getText(), new String(txtPass.getPassword()), (Role) cboRole.getSelectedItem()
        ), () -> {
            JOptionPane.showMessageDialog(this, "Cấp tài khoản thành công!", "Thành công", JOptionPane.INFORMATION_MESSAGE);
            refreshData();
        });
    }

    private void openEditAccountDialog() {
        int r = tblAcc.getSelectedRow();
        if (r < 0 || r >= displayedAccounts.size()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 tài khoản để cập nhật.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Account acc = displayedAccounts.get(r);
        JTextField txtUser = new JTextField(acc.username());
        txtUser.setEditable(false);
        JComboBox<Role> cboRole = new JComboBox<>(Role.values());
        cboRole.setSelectedItem(acc.role());
        JCheckBox chkActive = new JCheckBox("Cho phép đăng nhập", acc.active());
        chkActive.setOpaque(false);

        JPanel form = new JPanel(new MigLayout("insets 0, gap 14, wrap 1, fillx", "[grow, fill]"));
        form.add(StyledDialog.fieldGroup("Tài khoản", txtUser));
        form.add(StyledDialog.fieldGroup("Vai trò phân quyền", cboRole));
        form.add(StyledDialog.fieldGroup("Trạng thái", chkActive));

        if (!StyledDialog.showConfirmForm(this, "Cập nhật phân quyền tài khoản", form, "Lưu phân quyền", "Huỷ bỏ", 440)) {
            return;
        }
        AsyncTask.runVoid(this,
                () -> context.getStaffService().updateAccountRoleAndStatus(acc.id(), (Role) cboRole.getSelectedItem(), chkActive.isSelected()),
                this::refreshData);
    }

    private void unlockSelectedAccount() {
        int r = tblAcc.getSelectedRow();
        if (r < 0 || r >= displayedAccounts.size()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 tài khoản để mở khóa.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Account acc = displayedAccounts.get(r);
        AsyncTask.runVoid(this, () -> context.getStaffService().unlockAccount(acc.id()), () -> {
            JOptionPane.showMessageDialog(this, "Đã mở khóa tài khoản '" + acc.username() + "'.", "Thành công", JOptionPane.INFORMATION_MESSAGE);
            refreshData();
        });
    }

    private void resetSelectedPassword() {
        int r = tblAcc.getSelectedRow();
        if (r < 0 || r >= displayedAccounts.size()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 tài khoản để đặt lại mật khẩu.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Account acc = displayedAccounts.get(r);
        String newPw = JOptionPane.showInputDialog(this, "Nhập mật khẩu mới (>= 6 ký tự) cho '" + acc.username() + "':");
        if (newPw == null) return;
        AsyncTask.runVoid(this, () -> context.getStaffService().resetPassword(acc.id(), newPw), () -> {
            JOptionPane.showMessageDialog(this, "Đặt lại mật khẩu thành công!", "Thành công", JOptionPane.INFORMATION_MESSAGE);
            refreshData();
        });
    }
}
