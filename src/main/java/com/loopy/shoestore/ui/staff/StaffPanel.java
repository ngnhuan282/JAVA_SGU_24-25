package com.loopy.shoestore.ui.staff;

import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.domain.Account;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.Employee;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.domain.PermissionGroup;
import com.loopy.shoestore.ui.common.AsyncTask;
import com.loopy.shoestore.ui.common.PaginationBar;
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
import java.util.Locale;

/**
 * Full-CRUD Employee & Account RBAC Management panel with dynamic Custom Permission Groups,
 * search, dropdown filters, and pagination.
 */
public class StaffPanel extends JPanel {

    private final AppContext context;

    // Tab 1: Employees
    private final JComboBox<String> cboEmpStatus = UiUtils.styleFilterCombo(new JComboBox<>(
            new String[]{"Tất cả trạng thái", "Đang làm", "Nghỉ việc"}
    ));
    private final JTextField txtEmpSearch = UiUtils.searchField("Tìm mã NV, họ tên, SĐT, email...");
    private final DefaultTableModel empModel = new DefaultTableModel(
            new Object[]{"Mã NV", "Họ và tên", "SĐT", "Email", "Lương cơ bản", "Trạng thái"}, 0
    ) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable tblEmp = new JTable(empModel);
    private final PaginationBar empPagination = new PaginationBar(15, this::applyEmployeeFilter);
    private List<Employee> allEmployees = List.of();
    private List<Employee> displayedEmployees = List.of();

    // Tab 2: Accounts
    private final JComboBox<Object> cboAccGroup = UiUtils.styleFilterCombo(new JComboBox<>(
            new Object[]{"Tất cả nhóm quyền"}
    ));
    private final JComboBox<String> cboAccStatus = UiUtils.styleFilterCombo(new JComboBox<>(
            new String[]{"Tất cả trạng thái", "Hoạt động", "Đang bị khóa", "Vô hiệu hóa"}
    ));
    private final JTextField txtAccSearch = UiUtils.searchField("Tìm username, nhân viên, nhóm quyền...");
    private final DefaultTableModel accModel = new DefaultTableModel(
            new Object[]{"Username", "Nhân viên", "Nhóm quyền", "Sai MK", "Khóa đến", "Đăng nhập cuối", "Trạng thái"}, 0
    ) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable tblAcc = new JTable(accModel);
    private final PaginationBar accPagination = new PaginationBar(15, this::applyAccountFilter);
    private List<Account> allAccounts = List.of();
    private List<Account> displayedAccounts = List.of();
    private List<PermissionGroup> allGroups = List.of();
    private boolean suppressFilterEvents = false;

    public StaffPanel(AppContext context) {
        this.context = context;
        UiUtils.applyCanvasBackground(this);
        setLayout(new MigLayout("insets 16, gap 12, fill", "[grow]", "[grow]"));
        initUi();
    }

    private void initUi() {
        SessionContext sc = context.getSessionContext();
        boolean canCreate = sc.hasPermission(AppModule.STAFF, PermissionAction.CREATE);
        boolean canUpdate = sc.hasPermission(AppModule.STAFF, PermissionAction.UPDATE);
        boolean canDelete = sc.hasPermission(AppModule.STAFF, PermissionAction.DELETE);

        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(new Font("Segoe UI", Font.BOLD, 13));
        tabs.setBackground(ThemeManager.CANVAS_BG);

        // --- Tab 1: Employees ---
        JPanel empTab = new JPanel(new MigLayout("insets 14 0 0 0, gap 14, fill", "[grow]", "[][grow]"));
        UiUtils.applyCanvasBackground(empTab);

        JPanel empBar = UiUtils.createToolbarCard();
        JPanel empLeft = new JPanel(new MigLayout("insets 0, gap 4", "[][][]"));
        empLeft.setOpaque(false);

        JButton btnAddEmp = UiUtils.toolbarActionButton("Thêm", "act-add");
        btnAddEmp.setEnabled(canCreate);
        btnAddEmp.addActionListener(e -> openEmployeeDialog(null));

        JButton btnEditEmp = UiUtils.toolbarActionButton("Sửa", "act-edit");
        btnEditEmp.setEnabled(canUpdate);
        btnEditEmp.addActionListener(e -> {
            int r = tblEmp.getSelectedRow();
            if (r >= 0 && r < displayedEmployees.size()) openEmployeeDialog(displayedEmployees.get(r));
            else JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 nhân viên để sửa.", "Thông báo", JOptionPane.WARNING_MESSAGE);
        });

        JButton btnDeleteEmp = UiUtils.toolbarActionButton("Xóa", "act-delete");
        btnDeleteEmp.setEnabled(canDelete);
        btnDeleteEmp.addActionListener(e -> deleteSelectedEmployee());

        empLeft.add(btnAddEmp);
        empLeft.add(btnEditEmp);
        empLeft.add(btnDeleteEmp);

        JPanel empRight = new JPanel(new MigLayout("insets 0, gap 8, fillx", "[][grow][]"));
        empRight.setOpaque(false);
        cboEmpStatus.addActionListener(e -> { if (!suppressFilterEvents) { empPagination.resetToFirstPage(); applyEmployeeFilter(); } });
        txtEmpSearch.addActionListener(e -> { empPagination.resetToFirstPage(); applyEmployeeFilter(); });
        JButton btnRefreshEmp = UiUtils.refreshButton();
        btnRefreshEmp.addActionListener(e -> {
            suppressFilterEvents = true;
            txtEmpSearch.setText("");
            cboEmpStatus.setSelectedIndex(0);
            suppressFilterEvents = false;
            empPagination.resetToFirstPage();
            refreshData();
        });
        empRight.add(cboEmpStatus, "w 150!, h 38!");
        empRight.add(txtEmpSearch, "w 180:250:, growx, h 38!");
        empRight.add(btnRefreshEmp, "h 38!");

        empBar.add(empLeft);
        empBar.add(new JLabel(), "growx");
        empBar.add(empRight, "growx");
        empTab.add(empBar, "growx, wrap");

        if (canUpdate) {
            UiUtils.onDoubleClick(tblEmp, () -> {
                int r = tblEmp.getSelectedRow();
                if (r >= 0 && r < displayedEmployees.size()) openEmployeeDialog(displayedEmployees.get(r));
            });
        }
        empTab.add(UiUtils.wrapTableInCard(tblEmp, null, empPagination), "grow");
        tabs.addTab("  Hồ sơ Nhân viên  ", empTab);

        // --- Tab 2: Accounts ---
        JPanel accTab = new JPanel(new MigLayout("insets 14 0 0 0, gap 14, fill", "[grow]", "[][grow]"));
        UiUtils.applyCanvasBackground(accTab);

        JPanel accBar = UiUtils.createToolbarCard();
        JPanel accLeft = new JPanel(new MigLayout("insets 0, gap 4", "[][][][][]"));
        accLeft.setOpaque(false);

        JButton btnAddAcc = UiUtils.toolbarActionButton("Thêm", "act-add");
        btnAddAcc.setEnabled(canCreate);
        btnAddAcc.addActionListener(e -> openCreateAccountDialog());

        JButton btnEditAcc = UiUtils.toolbarActionButton("Sửa", "act-edit");
        btnEditAcc.setEnabled(canUpdate);
        btnEditAcc.setToolTipText("Đổi nhóm quyền / trạng thái tài khoản");
        btnEditAcc.addActionListener(e -> openEditAccountDialog());

        JButton btnDeleteAcc = UiUtils.toolbarActionButton("Xóa", "act-delete");
        btnDeleteAcc.setEnabled(canDelete);
        btnDeleteAcc.addActionListener(e -> deleteSelectedAccount());

        JButton btnUnlock = UiUtils.toolbarActionButton("Mở khóa", "act-unlock");
        btnUnlock.setEnabled(canUpdate);
        btnUnlock.addActionListener(e -> unlockSelectedAccount());

        JButton btnResetPw = UiUtils.toolbarActionButton("Đổi mật khẩu", "act-detail");
        btnResetPw.setEnabled(canUpdate);
        btnResetPw.addActionListener(e -> resetSelectedPassword());

        accLeft.add(btnAddAcc);
        accLeft.add(btnEditAcc);
        accLeft.add(btnDeleteAcc);
        accLeft.add(btnUnlock);
        accLeft.add(btnResetPw);

        JPanel accRight = new JPanel(new MigLayout("insets 0, gap 8, fillx", "[][][grow][]"));
        accRight.setOpaque(false);
        cboAccGroup.addActionListener(e -> { if (!suppressFilterEvents) { accPagination.resetToFirstPage(); applyAccountFilter(); } });
        cboAccStatus.addActionListener(e -> { if (!suppressFilterEvents) { accPagination.resetToFirstPage(); applyAccountFilter(); } });
        txtAccSearch.addActionListener(e -> { accPagination.resetToFirstPage(); applyAccountFilter(); });
        JButton btnRefreshAcc = UiUtils.refreshButton();
        btnRefreshAcc.addActionListener(e -> {
            suppressFilterEvents = true;
            txtAccSearch.setText("");
            cboAccGroup.setSelectedIndex(0);
            cboAccStatus.setSelectedIndex(0);
            suppressFilterEvents = false;
            accPagination.resetToFirstPage();
            refreshData();
        });
        accRight.add(cboAccGroup, "w 145!, h 38!");
        accRight.add(cboAccStatus, "w 125!, h 38!");
        accRight.add(txtAccSearch, "w 110:180:, growx, h 38!");
        accRight.add(btnRefreshAcc, "h 38!");

        accBar.add(accLeft);
        accBar.add(new JLabel(), "growx");
        accBar.add(accRight, "growx, wmin 0");
        accTab.add(accBar, "growx, wmin 0, wrap");

        if (canUpdate) {
            UiUtils.onDoubleClick(tblAcc, this::openEditAccountDialog);
        }
        accTab.add(UiUtils.wrapTableInCard(tblAcc, null, accPagination), "grow");
        tabs.addTab("  Tài khoản đăng nhập  ", accTab);

        add(tabs, "grow");
    }

    public void refreshData() {
        AsyncTask.run(this, () -> {
            List<Employee> emps = context.getStaffService().searchEmployees(null, false);
            List<Account> accs = context.getStaffService().listAccounts();
            List<PermissionGroup> groups = context.getPermissionService().listGroupsForAssignment(false);
            return new Object[]{emps, accs, groups};
        }, res -> {
            @SuppressWarnings("unchecked")
            List<Employee> emps = (List<Employee>) res[0];
            @SuppressWarnings("unchecked")
            List<Account> accs = (List<Account>) res[1];
            @SuppressWarnings("unchecked")
            List<PermissionGroup> groups = (List<PermissionGroup>) res[2];
            allEmployees = emps;
            allAccounts = accs;
            allGroups = groups;
            rebuildGroupFilterCombo();
            applyEmployeeFilter();
            applyAccountFilter();
        });
    }

    private void rebuildGroupFilterCombo() {
        Long prevId = cboAccGroup.getSelectedItem() instanceof PermissionGroup g ? g.id() : null;
        suppressFilterEvents = true;
        cboAccGroup.removeAllItems();
        cboAccGroup.addItem("Tất cả nhóm quyền");
        int selectIdx = 0;
        for (int i = 0; i < allGroups.size(); i++) {
            PermissionGroup g = allGroups.get(i);
            cboAccGroup.addItem(g);
            if (prevId != null && g.id() == prevId) {
                selectIdx = i + 1;
            }
        }
        cboAccGroup.setSelectedIndex(selectIdx);
        suppressFilterEvents = false;
    }

    private void applyEmployeeFilter() {
        String kw = txtEmpSearch.getText().trim().toLowerCase(Locale.ROOT);
        int statusIdx = cboEmpStatus.getSelectedIndex();

        List<Employee> filtered = allEmployees.stream()
                .filter(e -> statusIdx == 0 || (statusIdx == 1 && e.active()) || (statusIdx == 2 && !e.active()))
                .filter(e -> kw.isEmpty()
                        || e.code().toLowerCase(Locale.ROOT).contains(kw)
                        || e.fullName().toLowerCase(Locale.ROOT).contains(kw)
                        || e.phone().contains(kw)
                        || (e.email() != null && e.email().toLowerCase(Locale.ROOT).contains(kw)))
                .toList();

        displayedEmployees = empPagination.sliceList(filtered);
        empModel.setRowCount(0);
        for (Employee e : displayedEmployees) {
            empModel.addRow(new Object[]{
                    e.code(), e.fullName(), e.phone(), e.email(),
                    UiUtils.formatVnd(e.baseSalary()), e.active() ? "Đang làm" : "Nghỉ việc"
            });
        }
    }

    private void applyAccountFilter() {
        String kw = txtAccSearch.getText().trim().toLowerCase(Locale.ROOT);
        PermissionGroup filterGroup = cboAccGroup.getSelectedItem() instanceof PermissionGroup g ? g : null;
        int statusIdx = cboAccStatus.getSelectedIndex();
        LocalDateTime now = LocalDateTime.now();

        List<Account> filtered = allAccounts.stream()
                .filter(a -> filterGroup == null
                        || (a.permissionGroupId() != null && a.permissionGroupId().equals(filterGroup.id()))
                        || (a.permissionGroupId() == null && a.role().name().equalsIgnoreCase(filterGroup.code())))
                .filter(a -> switch (statusIdx) {
                    case 1 -> a.active() && !a.isLockedAt(now);
                    case 2 -> a.isLockedAt(now);
                    case 3 -> !a.active();
                    default -> true;
                })
                .filter(a -> kw.isEmpty()
                        || a.username().toLowerCase(Locale.ROOT).contains(kw)
                        || a.employeeCode().toLowerCase(Locale.ROOT).contains(kw)
                        || a.employeeFullName().toLowerCase(Locale.ROOT).contains(kw)
                        || a.effectiveGroupDisplayName().toLowerCase(Locale.ROOT).contains(kw))
                .toList();

        displayedAccounts = accPagination.sliceList(filtered);
        accModel.setRowCount(0);
        for (Account a : displayedAccounts) {
            String lockText = a.isLockedAt(now) ? UiUtils.formatDateTime(a.lockedUntil()) : "—";
            accModel.addRow(new Object[]{
                    a.username(),
                    a.employeeCode() + " — " + a.employeeFullName(),
                    a.effectiveGroupDisplayName(),
                    a.failedAttempts(),
                    lockText,
                    UiUtils.formatDateTime(a.lastLoginAt()),
                    a.active() ? "Hoạt động" : "Vô hiệu hóa"
            });
        }
    }

    private void deleteSelectedEmployee() {
        int r = tblEmp.getSelectedRow();
        if (r < 0 || r >= displayedEmployees.size()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 nhân viên để xóa.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Employee emp = displayedEmployees.get(r);
        int confirm = JOptionPane.showConfirmDialog(
                this,
                "Bạn có chắc muốn xóa hồ sơ nhân viên '" + emp.code() + " — " + emp.fullName() + "'?\n"
                        + "(Nếu nhân viên đã phát sinh giao dịch hoặc tài khoản, hệ thống sẽ chuyển sang Nghỉ việc và khóa tài khoản.)",
                "Xác nhận xóa nhân viên",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        );
        if (confirm != JOptionPane.YES_OPTION) return;

        AsyncTask.run(this, () -> context.getStaffService().deleteEmployee(emp.id()), hardDeleted -> {
            String msg = hardDeleted
                    ? "Đã xóa hồ sơ nhân viên '" + emp.fullName() + "'."
                    : "Nhân viên '" + emp.fullName() + "' đã có dữ liệu liên quan nên đã chuyển sang Nghỉ việc.";
            JOptionPane.showMessageDialog(this, msg, "Thành công", JOptionPane.INFORMATION_MESSAGE);
            refreshData();
        });
    }

    private void deleteSelectedAccount() {
        int r = tblAcc.getSelectedRow();
        if (r < 0 || r >= displayedAccounts.size()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 tài khoản để xóa.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Account acc = displayedAccounts.get(r);
        int confirm = JOptionPane.showConfirmDialog(
                this,
                "Bạn có chắc muốn xóa tài khoản '" + acc.username() + "'?\n"
                        + "(Nếu tài khoản đã có nhật ký hệ thống, hệ thống sẽ chuyển sang trạng thái Vô hiệu hóa.)",
                "Xác nhận xóa tài khoản",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        );
        if (confirm != JOptionPane.YES_OPTION) return;

        AsyncTask.run(this, () -> context.getStaffService().deleteAccount(acc.id()), hardDeleted -> {
            String msg = hardDeleted
                    ? "Đã xóa tài khoản '" + acc.username() + "'."
                    : "Tài khoản '" + acc.username() + "' đã có nhật ký thao tác nên đã được Vô hiệu hóa.";
            JOptionPane.showMessageDialog(this, msg, "Thành công", JOptionPane.INFORMATION_MESSAGE);
            refreshData();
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
        List<Employee> availableEmps = allEmployees.stream()
                .filter(e -> e.active() && allAccounts.stream().noneMatch(a -> a.employeeId() == e.id()))
                .toList();
        if (availableEmps.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Tất cả nhân viên đang làm việc đều đã có tài khoản.", "Thông báo", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        List<PermissionGroup> activeGroups = allGroups.stream().filter(PermissionGroup::active).toList();
        if (activeGroups.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Chưa có nhóm quyền hoạt động nào. Vui lòng tạo nhóm quyền trước.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }

        JComboBox<String> cboEmp = UiUtils.styleFilterCombo(new JComboBox<>(availableEmps.stream().map(e -> e.code() + " — " + e.fullName()).toArray(String[]::new)));
        JTextField txtUser = new JTextField();
        JPasswordField txtPass = new JPasswordField();
        JComboBox<PermissionGroup> cboGroup = UiUtils.styleFilterCombo(new JComboBox<>(activeGroups.toArray(PermissionGroup[]::new)));

        JPanel form = new JPanel(new MigLayout("insets 0, gap 14, wrap 2, fillx", "[grow, fill][grow, fill]"));
        form.add(StyledDialog.fieldGroup("Nhân viên *", cboEmp), "span 2");
        form.add(StyledDialog.fieldGroup("Tên đăng nhập *", txtUser));
        form.add(StyledDialog.fieldGroup("Mật khẩu khởi tạo *", txtPass));
        form.add(StyledDialog.fieldGroup("Nhóm quyền (Hệ thống hoặc Tùy chỉnh) *", cboGroup), "span 2");

        if (!StyledDialog.showConfirmForm(this, "Cấp tài khoản đăng nhập", form, "Cấp tài khoản", "Huỷ bỏ", 540)) {
            return;
        }
        Employee emp = availableEmps.get(cboEmp.getSelectedIndex());
        PermissionGroup chosenGroup = (PermissionGroup) cboGroup.getSelectedItem();
        if (chosenGroup == null) return;

        AsyncTask.runVoid(this, () -> context.getStaffService().createAccountWithGroup(
                emp.id(), txtUser.getText(), new String(txtPass.getPassword()), chosenGroup.id()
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
        List<PermissionGroup> activeGroups = allGroups.stream().filter(PermissionGroup::active).toList();
        if (activeGroups.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Chưa có nhóm quyền hoạt động nào.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }

        JTextField txtUser = new JTextField(acc.username());
        txtUser.setEditable(false);
        JComboBox<PermissionGroup> cboGroup = UiUtils.styleFilterCombo(new JComboBox<>(activeGroups.toArray(PermissionGroup[]::new)));
        for (int i = 0; i < activeGroups.size(); i++) {
            PermissionGroup g = activeGroups.get(i);
            if ((acc.permissionGroupId() != null && g.id() == acc.permissionGroupId())
                    || (acc.permissionGroupId() == null && g.code().equalsIgnoreCase(acc.role().name()))) {
                cboGroup.setSelectedIndex(i);
                break;
            }
        }
        JCheckBox chkActive = new JCheckBox("Cho phép đăng nhập", acc.active());
        chkActive.setOpaque(false);

        JPanel form = new JPanel(new MigLayout("insets 0, gap 14, wrap 1, fillx", "[grow, fill]"));
        form.add(StyledDialog.fieldGroup("Tài khoản", txtUser));
        form.add(StyledDialog.fieldGroup("Nhóm quyền (Hệ thống hoặc Tùy chỉnh)", cboGroup));
        form.add(StyledDialog.fieldGroup("Trạng thái", chkActive));

        if (!StyledDialog.showConfirmForm(this, "Cập nhật nhóm quyền tài khoản", form, "Lưu thay đổi", "Huỷ bỏ", 460)) {
            return;
        }
        PermissionGroup chosenGroup = (PermissionGroup) cboGroup.getSelectedItem();
        if (chosenGroup == null) return;

        AsyncTask.runVoid(this,
                () -> context.getStaffService().updateAccountGroupAndStatus(acc.id(), chosenGroup.id(), chkActive.isSelected()),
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
