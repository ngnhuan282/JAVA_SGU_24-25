package com.loopy.shoestore.ui.permission;

import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.AuthenticatedUser;
import com.loopy.shoestore.domain.GroupPermission;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.domain.PermissionGroup;
import com.loopy.shoestore.ui.common.AsyncTask;
import com.loopy.shoestore.ui.common.PaginationBar;
import com.loopy.shoestore.ui.common.StyledDialog;
import com.loopy.shoestore.ui.common.UiUtils;
import com.loopy.shoestore.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Fully Dynamic Custom Permission Group & Module CRUD Matrix manager:
 * - Left Card: Create / Edit / Delete arbitrary custom permission groups with search, type filter & pagination.
 * - Right Card: Interactive Xem / Thêm / Sửa / Xóa matrix per AppModule saved live to MySQL.
 */
public class PermissionPanel extends JPanel {

    private final AppContext context;

    // Toolbar & filters
    private final JComboBox<String> cboTypeFilter = UiUtils.styleFilterCombo(new JComboBox<>(
            new String[]{"Tất cả loại nhóm", "Nhóm hệ thống", "Nhóm tùy chỉnh"}
    ));
    private final JTextField txtSearch = UiUtils.searchField("Tìm mã, tên, mô tả nhóm quyền...");

    private JButton btnAddGroup;
    private JButton btnEditGroup;
    private JButton btnDeleteGroup;
    private JButton btnSaveMatrix;
    private JButton btnResetDefaults;
    private JButton btnQuickSelectAll;
    private JButton btnQuickClearAll;

    // Left: Permission Groups table
    private final DefaultTableModel groupModel = new DefaultTableModel(
            new Object[]{"Mã nhóm", "Tên nhóm quyền", "Loại", "Số TK", "Trạng thái"}, 0
    ) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable tblGroups = new JTable(groupModel);
    private final PaginationBar groupPagination = new PaginationBar(15, this::applyGroupFilter, true);
    private List<PermissionGroup> allGroups = List.of();
    private List<PermissionGroup> displayedGroups = List.of();
    private PermissionGroup selectedGroup;
    private Long pendingSelectGroupId;

    // Right: Module CRUD Matrix
    private final JLabel lblMatrixTitle = new JLabel("Ma trận phân quyền chi tiết");
    private final JLabel lblMatrixSubtitle = new JLabel("Chọn một nhóm quyền bên trái để xem và cấu hình quyền Xem / Thêm / Sửa / Xóa.");
    private final MatrixTableModel matrixModel = new MatrixTableModel();
    private final JTable tblMatrix = new JTable(matrixModel);

    private boolean canCreate;
    private boolean canUpdate;
    private boolean canDelete;
    private boolean suppressSelectionEvents = false;
    private boolean suppressFilterEvents = false;

    public PermissionPanel(AppContext context) {
        this.context = context;
        UiUtils.applyCanvasBackground(this);
        setLayout(new MigLayout("insets 16, gap 12, fill", "[grow, fill]", "[][grow, fill]"));
        initUi();
    }

    private void initUi() {
        SessionContext sc = context.getSessionContext();
        canCreate = sc.hasPermission(AppModule.PERMISSION, PermissionAction.CREATE);
        canUpdate = sc.hasPermission(AppModule.PERMISSION, PermissionAction.UPDATE);
        canDelete = sc.hasPermission(AppModule.PERMISSION, PermissionAction.DELETE);

        // 1. Floating White Action Toolbar
        JPanel toolbar = UiUtils.createToolbarCard();
        JPanel leftActions = new JPanel(new MigLayout("insets 0, gap 4", "[][][][][]"));
        leftActions.setOpaque(false);

        btnAddGroup = UiUtils.toolbarActionButton("Thêm", "act-add");
        btnAddGroup.setEnabled(canCreate);
        btnAddGroup.setToolTipText("Tạo nhóm quyền tùy chỉnh mới");
        btnAddGroup.addActionListener(e -> openCreateGroupDialog());

        btnEditGroup = UiUtils.toolbarActionButton("Sửa", "act-edit");
        btnEditGroup.setEnabled(false);
        btnEditGroup.setToolTipText("Sửa tên, mô tả hoặc trạng thái nhóm quyền");
        btnEditGroup.addActionListener(e -> openEditGroupDialog());

        btnDeleteGroup = UiUtils.toolbarActionButton("Xóa", "act-delete");
        btnDeleteGroup.setEnabled(false);
        btnDeleteGroup.setToolTipText("Xóa nhóm quyền tùy chỉnh chưa gán cho tài khoản nào");
        btnDeleteGroup.addActionListener(e -> deleteSelectedGroup());

        btnSaveMatrix = UiUtils.toolbarActionButton("Lưu quyền", "act-check");
        btnSaveMatrix.setEnabled(false);
        btnSaveMatrix.setToolTipText("Lưu ma trận Xem / Thêm / Sửa / Xóa cho nhóm quyền đang chọn");
        btnSaveMatrix.addActionListener(e -> saveSelectedMatrix());

        btnResetDefaults = UiUtils.toolbarActionButton("Mặc định", "act-unlock");
        btnResetDefaults.setEnabled(false);
        btnResetDefaults.setToolTipText("Khôi phục quyền gốc cho nhóm hệ thống");
        btnResetDefaults.addActionListener(e -> resetSelectedSystemGroup());

        leftActions.add(btnAddGroup);
        leftActions.add(btnEditGroup);
        leftActions.add(btnDeleteGroup);
        leftActions.add(btnSaveMatrix);
        leftActions.add(btnResetDefaults);

        JPanel rightFilter = new JPanel(new MigLayout("insets 0, gap 8, fillx", "[][grow][]"));
        rightFilter.setOpaque(false);
        cboTypeFilter.addActionListener(e -> {
            if (!suppressFilterEvents) {
                groupPagination.resetToFirstPage();
                applyGroupFilter();
            }
        });
        txtSearch.addActionListener(e -> {
            groupPagination.resetToFirstPage();
            applyGroupFilter();
        });
        JButton btnRefresh = UiUtils.refreshButton();
        btnRefresh.addActionListener(e -> {
            suppressFilterEvents = true;
            cboTypeFilter.setSelectedIndex(0);
            txtSearch.setText("");
            suppressFilterEvents = false;
            groupPagination.resetToFirstPage();
            refreshData();
        });

        rightFilter.add(cboTypeFilter, "w 140!, h 38!");
        rightFilter.add(txtSearch, "w 120:190:, growx, h 38!");
        rightFilter.add(btnRefresh, "h 38!");

        toolbar.add(leftActions);
        toolbar.add(new JLabel(), "growx");
        toolbar.add(rightFilter, "growx, wmin 0");
        add(toolbar, "growx, wmin 0, wrap");

        // 2. Main Split Workspace: Left Groups List (42%) | Right CRUD Matrix (58%)
        JPanel splitPanel = new JPanel(new MigLayout("insets 0, gap 12, fill", "[42%, grow, fill][58%, grow, fill]", "[grow]"));
        splitPanel.setOpaque(false);

        // Left Card: Groups Table
        JPanel groupsCard = UiUtils.wrapTableInCard(tblGroups, "Danh sách Nhóm quyền", groupPagination);
        tblGroups.getColumnModel().getColumn(0).setPreferredWidth(88);
        tblGroups.getColumnModel().getColumn(1).setPreferredWidth(145);
        tblGroups.getColumnModel().getColumn(2).setPreferredWidth(76);
        tblGroups.getColumnModel().getColumn(3).setPreferredWidth(48);
        tblGroups.getColumnModel().getColumn(4).setPreferredWidth(78);

        tblGroups.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !suppressSelectionEvents) {
                onGroupSelectionChanged();
            }
        });
        if (canUpdate) {
            UiUtils.onDoubleClick(tblGroups, this::openEditGroupDialog);
        }

        // Right Card: Live Checkbox Matrix
        JPanel matrixCard = buildMatrixCard();

        splitPanel.add(groupsCard, "grow, wmin 0");
        splitPanel.add(matrixCard, "grow, wmin 0");
        add(splitPanel, "grow, wmin 0");
    }

    private JPanel buildMatrixCard() {
        UiUtils.styleTable(tblMatrix);
        tblMatrix.getColumnModel().getColumn(0).setPreferredWidth(210);
        for (int c = 1; c <= 4; c++) {
            tblMatrix.getColumnModel().getColumn(c).setMinWidth(50);
            tblMatrix.getColumnModel().getColumn(c).setPreferredWidth(62);
            tblMatrix.getColumnModel().getColumn(c).setMaxWidth(84);
        }

        JScrollPane scroll = new JScrollPane(tblMatrix);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Color.WHITE);

        JPanel header = new JPanel(new MigLayout("insets 10 14 10 14, gap 6, fillx", "[grow, fill][][]", "[]2[]"));
        header.setOpaque(false);
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, ThemeManager.BORDER_LIGHT));

        lblMatrixTitle.setFont(new Font("Segoe UI", Font.BOLD, 14));
        lblMatrixTitle.setForeground(ThemeManager.BRAND_TEXT_NAVY);
        lblMatrixSubtitle.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblMatrixSubtitle.setForeground(ThemeManager.TEXT_MUTED);

        btnQuickSelectAll = UiUtils.outlineButton("Chọn hết", null);
        btnQuickSelectAll.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnQuickSelectAll.setEnabled(false);
        btnQuickSelectAll.addActionListener(e -> matrixModel.setAll(true));

        btnQuickClearAll = UiUtils.outlineButton("Bỏ hết", null);
        btnQuickClearAll.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnQuickClearAll.setEnabled(false);
        btnQuickClearAll.addActionListener(e -> matrixModel.setAll(false));

        header.add(lblMatrixTitle, "growx, wmin 0");
        header.add(btnQuickSelectAll, "spany 2, h 30!");
        header.add(btnQuickClearAll, "spany 2, h 30!, wrap");
        header.add(lblMatrixSubtitle, "growx, wmin 0");

        JPanel footer = new JPanel(new MigLayout("insets 8 14 8 14, fillx", "[grow, fill]"));
        footer.setOpaque(false);
        footer.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeManager.BORDER_LIGHT));
        JLabel lblTip = new JLabel(
                "Mẹo: Sau khi tạo nhóm quyền, vào Nhân viên & Tài khoản → Tài khoản để gán. Bật Thêm/Sửa/Xóa sẽ tự bật Xem."
        );
        lblTip.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblTip.setForeground(ThemeManager.TEXT_SECONDARY);
        footer.add(lblTip, "growx, wmin 0");

        JPanel card = UiUtils.createCard(new BorderLayout());
        card.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
        card.add(header, BorderLayout.NORTH);
        card.add(scroll, BorderLayout.CENTER);
        card.add(footer, BorderLayout.SOUTH);
        return card;
    }

    public void refreshData() {
        if (pendingSelectGroupId == null && selectedGroup != null) {
            pendingSelectGroupId = selectedGroup.id();
        }
        AsyncTask.run(this, () -> context.getPermissionService().listGroups(null, false), groups -> {
            allGroups = groups;
            applyGroupFilter();
        });
    }

    private void applyGroupFilter() {
        String kw = txtSearch.getText().trim().toLowerCase(Locale.ROOT);
        int typeIdx = cboTypeFilter.getSelectedIndex();

        List<PermissionGroup> filtered = allGroups.stream()
                .filter(g -> typeIdx == 0
                        || (typeIdx == 1 && g.systemGroup())
                        || (typeIdx == 2 && !g.systemGroup()))
                .filter(g -> kw.isEmpty()
                        || g.code().toLowerCase(Locale.ROOT).contains(kw)
                        || g.name().toLowerCase(Locale.ROOT).contains(kw)
                        || (g.description() != null && g.description().toLowerCase(Locale.ROOT).contains(kw)))
                .toList();

        displayedGroups = groupPagination.sliceList(filtered);

        suppressSelectionEvents = true;
        groupModel.setRowCount(0);
        int selectRow = -1;
        Long targetId = pendingSelectGroupId != null
                ? pendingSelectGroupId
                : (selectedGroup != null ? selectedGroup.id() : null);

        for (int i = 0; i < displayedGroups.size(); i++) {
            PermissionGroup g = displayedGroups.get(i);
            groupModel.addRow(new Object[]{
                    g.code(),
                    g.name(),
                    g.systemGroup() ? "Hệ thống" : "Tùy chỉnh",
                    g.assignedAccountCount(),
                    g.active() ? "Hoạt động" : "Tạm khóa"
            });
            if (targetId != null && g.id() == targetId) {
                selectRow = i;
            }
        }
        pendingSelectGroupId = null;
        if (selectRow < 0 && !displayedGroups.isEmpty()) {
            selectRow = 0;
        }
        if (selectRow >= 0) {
            tblGroups.setRowSelectionInterval(selectRow, selectRow);
        } else {
            tblGroups.clearSelection();
        }
        suppressSelectionEvents = false;

        onGroupSelectionChanged();
    }

    private void onGroupSelectionChanged() {
        int r = tblGroups.getSelectedRow();
        if (r < 0 || r >= displayedGroups.size()) {
            selectedGroup = null;
            lblMatrixTitle.setText("Ma trận phân quyền chi tiết");
            lblMatrixSubtitle.setText("Chưa chọn nhóm quyền nào.");
            matrixModel.clear();
            updateButtonStates();
            return;
        }

        PermissionGroup group = displayedGroups.get(r);
        selectedGroup = group;
        lblMatrixTitle.setText("Ma trận phân quyền — " + group.name() + " (" + group.code() + ")");
        String desc = (group.description() != null && !group.description().isBlank())
                ? group.description()
                : (group.systemGroup() ? "Nhóm quyền mặc định của hệ thống." : "Nhóm quyền tùy chỉnh.");
        lblMatrixSubtitle.setText(desc + " • " + group.assignedAccountCount() + " tài khoản đang dùng");
        updateButtonStates();

        AuthenticatedUser actor = context.getSessionContext().getCurrentUser().orElse(null);
        boolean lockPermissionModule = "ADMIN".equalsIgnoreCase(group.code())
                || (actor != null && actor.permissionGroupId() != null && actor.permissionGroupId().equals(group.id()));

        AsyncTask.run(this, () -> context.getPermissionService().getPermissionsForGroup(group.id()), rows -> {
            if (selectedGroup != null && selectedGroup.id() == group.id()) {
                matrixModel.setRows(group, rows, canUpdate, lockPermissionModule);
            }
        });
    }

    private void updateButtonStates() {
        boolean hasSel = selectedGroup != null;
        btnEditGroup.setEnabled(canUpdate && hasSel);
        btnDeleteGroup.setEnabled(canDelete && hasSel && !selectedGroup.systemGroup());
        btnSaveMatrix.setEnabled(canUpdate && hasSel);
        btnResetDefaults.setEnabled(canUpdate && hasSel && selectedGroup.systemGroup());
        btnQuickSelectAll.setEnabled(canUpdate && hasSel);
        btnQuickClearAll.setEnabled(canUpdate && hasSel);
    }

    // -------------------------------------------------------------------------
    // Group CRUD Dialogs & Actions
    // -------------------------------------------------------------------------

    private void openCreateGroupDialog() {
        JTextField txtName = new JTextField();
        JTextField txtCode = new JTextField();
        JTextField txtDesc = new JTextField();

        List<Object> templateOptions = new ArrayList<>();
        templateOptions.add("— Nhóm trống (tự tích chọn sau) —");
        templateOptions.addAll(allGroups);
        JComboBox<Object> cboTemplate = UiUtils.styleFilterCombo(new JComboBox<>(templateOptions.toArray()));

        JPanel form = new JPanel(new MigLayout("insets 0, gap 14, wrap 2, fillx", "[grow, fill][grow, fill]"));
        form.add(StyledDialog.fieldGroup("Tên nhóm quyền *", txtName));
        form.add(StyledDialog.fieldGroup("Mã nhóm (để trống = tự sinh NQ...)", txtCode));
        form.add(StyledDialog.fieldGroup("Sao chép bộ quyền khởi tạo từ", cboTemplate), "span 2");
        form.add(StyledDialog.fieldGroup("Mô tả vai trò / phạm vi công việc", txtDesc), "span 2");

        if (!StyledDialog.showConfirmForm(this, "Thêm nhóm quyền mới", form, "Tạo nhóm quyền", "Huỷ bỏ", 600)) {
            return;
        }

        Long templateId = cboTemplate.getSelectedItem() instanceof PermissionGroup g ? g.id() : null;
        AsyncTask.run(this, () -> context.getPermissionService().createGroup(
                txtCode.getText(), txtName.getText(), txtDesc.getText(), templateId, null
        ), created -> {
            pendingSelectGroupId = created.id();
            JOptionPane.showMessageDialog(
                    this,
                    "Đã tạo nhóm quyền '" + created.name() + "' (" + created.code() + ") thành công!\n"
                            + "Bạn có thể tinh chỉnh chi tiết quyền Xem/Thêm/Sửa/Xóa ở bảng bên phải rồi nhấn Lưu quyền.",
                    "Tạo nhóm quyền thành công",
                    JOptionPane.INFORMATION_MESSAGE
            );
            refreshData();
        });
    }

    private void openEditGroupDialog() {
        if (selectedGroup == null) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 nhóm quyền để sửa.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        PermissionGroup group = selectedGroup;

        JTextField txtCode = new JTextField(group.code());
        txtCode.setEditable(false);
        JTextField txtName = new JTextField(group.name());
        JTextField txtDesc = new JTextField(group.description() != null ? group.description() : "");
        JCheckBox chkActive = new JCheckBox("Nhóm quyền đang hoạt động", group.active());
        chkActive.setOpaque(false);
        if (group.systemGroup()) {
            chkActive.setEnabled(false);
            chkActive.setToolTipText("Nhóm quyền hệ thống luôn ở trạng thái hoạt động");
        }

        JPanel form = new JPanel(new MigLayout("insets 0, gap 14, wrap 2, fillx", "[grow, fill][grow, fill]"));
        form.add(StyledDialog.fieldGroup("Mã nhóm", txtCode));
        form.add(StyledDialog.fieldGroup("Tên nhóm quyền *", txtName));
        form.add(StyledDialog.fieldGroup("Mô tả", txtDesc), "span 2");
        form.add(StyledDialog.fieldGroup("Trạng thái", chkActive), "span 2");

        if (!StyledDialog.showConfirmForm(this, "Cập nhật thông tin nhóm quyền", form, "Lưu thay đổi", "Huỷ bỏ", 560)) {
            return;
        }

        AsyncTask.run(this, () -> context.getPermissionService().updateGroupInfo(
                group.id(), txtName.getText(), txtDesc.getText(), chkActive.isSelected()
        ), updated -> {
            pendingSelectGroupId = updated.id();
            JOptionPane.showMessageDialog(this, "Đã cập nhật nhóm quyền '" + updated.name() + "'.",
                    "Thành công", JOptionPane.INFORMATION_MESSAGE);
            refreshData();
        });
    }

    private void deleteSelectedGroup() {
        if (selectedGroup == null) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 nhóm quyền tùy chỉnh để xóa.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        PermissionGroup group = selectedGroup;
        if (group.systemGroup()) {
            JOptionPane.showMessageDialog(this, "Không thể xóa nhóm quyền hệ thống mặc định.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(
                this,
                "Bạn có chắc muốn xóa nhóm quyền '" + group.name() + "' (" + group.code() + ")?\n"
                        + "(Thao tác sẽ xóa toàn bộ ma trận quyền của nhóm này.)",
                "Xác nhận xóa nhóm quyền",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        );
        if (confirm != JOptionPane.YES_OPTION) return;

        AsyncTask.runVoid(this, () -> context.getPermissionService().deleteGroup(group.id()), () -> {
            selectedGroup = null;
            pendingSelectGroupId = null;
            JOptionPane.showMessageDialog(this, "Đã xóa nhóm quyền '" + group.name() + "' thành công.",
                    "Thành công", JOptionPane.INFORMATION_MESSAGE);
            refreshData();
        });
    }

    private void saveSelectedMatrix() {
        if (selectedGroup == null) return;
        PermissionGroup group = selectedGroup;
        List<GroupPermission> current = matrixModel.toGroupPermissions();

        AsyncTask.run(this, () -> context.getPermissionService().updateGroupPermissions(group.id(), current), saved -> {
            AuthenticatedUser actor = context.getSessionContext().getCurrentUser().orElse(null);
            boolean lockPerm = "ADMIN".equalsIgnoreCase(group.code())
                    || (actor != null && actor.permissionGroupId() != null && actor.permissionGroupId().equals(group.id()));
            matrixModel.setRows(group, saved, canUpdate, lockPerm);
            JOptionPane.showMessageDialog(
                    this,
                    "Đã lưu ma trận phân quyền cho nhóm '" + group.name() + "' thành công!\n"
                            + "Tài khoản thuộc nhóm này sẽ áp dụng quyền mới ngay khi đăng nhập.",
                    "Lưu phân quyền thành công",
                    JOptionPane.INFORMATION_MESSAGE
            );
        });
    }

    private void resetSelectedSystemGroup() {
        if (selectedGroup == null || !selectedGroup.systemGroup()) return;
        PermissionGroup group = selectedGroup;
        int confirm = JOptionPane.showConfirmDialog(
                this,
                "Khôi phục toàn bộ quyền Xem/Thêm/Sửa/Xóa mặc định cho nhóm hệ thống '" + group.name() + "'?",
                "Khôi phục mặc định",
                JOptionPane.YES_NO_OPTION
        );
        if (confirm != JOptionPane.YES_OPTION) return;

        AsyncTask.run(this, () -> context.getPermissionService().resetSystemGroupToDefaults(group.id()), saved -> {
            AuthenticatedUser actor = context.getSessionContext().getCurrentUser().orElse(null);
            boolean lockPerm = "ADMIN".equalsIgnoreCase(group.code())
                    || (actor != null && actor.permissionGroupId() != null && actor.permissionGroupId().equals(group.id()));
            matrixModel.setRows(group, saved, canUpdate, lockPerm);
            JOptionPane.showMessageDialog(this, "Đã khôi phục quyền mặc định cho '" + group.name() + "'.",
                    "Thành công", JOptionPane.INFORMATION_MESSAGE);
        });
    }

    // -------------------------------------------------------------------------
    // Interactive Checkbox Matrix TableModel
    // -------------------------------------------------------------------------

    private static final class MatrixTableModel extends AbstractTableModel {

        private static final String[] COLUMNS = {"Phân hệ / Chức năng", "Xem", "Thêm", "Sửa", "Xóa"};

        private static final class RowState {
            final long id;
            final AppModule module;
            boolean view;
            boolean create;
            boolean update;
            boolean delete;

            RowState(GroupPermission gp) {
                this.id = gp.id();
                this.module = gp.module();
                this.view = gp.canView();
                this.create = gp.canCreate();
                this.update = gp.canUpdate();
                this.delete = gp.canDelete();
            }
        }

        private PermissionGroup group;
        private boolean editable = false;
        private boolean lockPermissionSelfLockout = false;
        private final List<RowState> rows = new ArrayList<>();

        void clear() {
            this.group = null;
            this.editable = false;
            this.lockPermissionSelfLockout = false;
            this.rows.clear();
            fireTableDataChanged();
        }

        void setRows(PermissionGroup group, List<GroupPermission> list, boolean editable, boolean lockPermissionSelfLockout) {
            this.group = group;
            this.editable = editable;
            this.lockPermissionSelfLockout = lockPermissionSelfLockout;
            this.rows.clear();
            for (GroupPermission gp : list) {
                this.rows.add(new RowState(gp));
            }
            fireTableDataChanged();
        }

        void setAll(boolean checked) {
            if (!editable) return;
            for (RowState r : rows) {
                r.view = checked;
                r.create = checked;
                r.update = checked;
                r.delete = checked;
                if (lockPermissionSelfLockout && r.module == AppModule.PERMISSION) {
                    r.view = true;
                    r.update = true;
                }
            }
            fireTableDataChanged();
        }

        List<GroupPermission> toGroupPermissions() {
            long gid = group != null ? group.id() : 0L;
            List<GroupPermission> out = new ArrayList<>(rows.size());
            for (RowState r : rows) {
                out.add(new GroupPermission(r.id, gid, r.module, r.view, r.create, r.update, r.delete));
            }
            return out;
        }

        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return COLUMNS.length; }
        @Override public String getColumnName(int col) { return COLUMNS[col]; }

        @Override
        public Class<?> getColumnClass(int col) {
            return col == 0 ? String.class : Boolean.class;
        }

        @Override
        public boolean isCellEditable(int row, int col) {
            if (!editable || col == 0) return false;
            RowState r = rows.get(row);
            if (lockPermissionSelfLockout && r.module == AppModule.PERMISSION && (col == 1 || col == 3)) {
                return false;
            }
            return true;
        }

        @Override
        public Object getValueAt(int row, int col) {
            RowState r = rows.get(row);
            return switch (col) {
                case 0 -> r.module.getDisplayName();
                case 1 -> r.view;
                case 2 -> r.create;
                case 3 -> r.update;
                case 4 -> r.delete;
                default -> "";
            };
        }

        @Override
        public void setValueAt(Object aValue, int row, int col) {
            if (!(aValue instanceof Boolean val)) return;
            RowState r = rows.get(row);
            switch (col) {
                case 1 -> {
                    r.view = val;
                    if (!val) {
                        r.create = false;
                        r.update = false;
                        r.delete = false;
                    }
                }
                case 2 -> {
                    r.create = val;
                    if (val) r.view = true;
                }
                case 3 -> {
                    r.update = val;
                    if (val) r.view = true;
                }
                case 4 -> {
                    r.delete = val;
                    if (val) r.view = true;
                }
            }
            fireTableRowsUpdated(row, row);
        }
    }
}
