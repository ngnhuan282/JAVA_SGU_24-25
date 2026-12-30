package com.loopy.shoestore.ui.audit;

import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.domain.AuditLog;
import com.loopy.shoestore.ui.common.AsyncTask;
import com.loopy.shoestore.ui.common.PaginationBar;
import com.loopy.shoestore.ui.common.StyledDialog;
import com.loopy.shoestore.ui.common.UiUtils;
import com.loopy.shoestore.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;
import java.awt.Font;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;

/**
 * Clean White-Card Audit Log explorer with Sky-Blue modal JSON before/after inspection.
 */
public class AuditLogPanel extends JPanel {

    private final AppContext context;

    private final JComboBox<String> cboEntityType = UiUtils.styleFilterCombo(new JComboBox<>(new String[]{
            "Tất cả đối tượng", "ORDER", "PRODUCT", "PRODUCT_VARIANT", "PURCHASE_ORDER",
            "CASH_SHIFT", "CUSTOMER", "SUPPLIER", "PROMOTION", "EMPLOYEE", "ACCOUNT", "ROLE_PERMISSION"
    }));
    private final JTextField txtActor = UiUtils.searchField("Lọc theo username...");
    private final JTextField txtAction = UiUtils.searchField("Lọc hành động (ORDER_CANCELLED...)");
    private boolean suppressFilterEvents = false;
    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{"Thời gian", "Người thao tác", "Hành động", "Đối tượng", "Mã đối tượng", "Giá trị cũ", "Giá trị mới"}, 0
    ) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable table = new JTable(model);
    private final PaginationBar paginationBar = new PaginationBar(15, this::refreshData);
    private List<AuditLog> displayed = List.of();

    public AuditLogPanel(AppContext context) {
        this.context = context;
        UiUtils.applyCanvasBackground(this);
        setLayout(new MigLayout("insets 16, gap 14, fill", "[grow]", "[][grow]"));
        initUi();
    }

    private void initUi() {
        JPanel toolbar = UiUtils.createToolbarCard();
        JButton btnDetail = UiUtils.toolbarActionButton("Chi tiết", "act-detail");
        btnDetail.addActionListener(e -> showSelectedDetail());

        JPanel rightFilters = new JPanel(new MigLayout("insets 0, gap 8, fillx", "[][grow][grow][]"));
        rightFilters.setOpaque(false);
        cboEntityType.addActionListener(e -> { if (!suppressFilterEvents) { paginationBar.resetToFirstPage(); refreshData(); } });
        txtActor.addActionListener(e -> { paginationBar.resetToFirstPage(); refreshData(); });
        txtAction.addActionListener(e -> { paginationBar.resetToFirstPage(); refreshData(); });
        JButton btnRefresh = UiUtils.refreshButton();
        btnRefresh.addActionListener(e -> {
            suppressFilterEvents = true;
            cboEntityType.setSelectedIndex(0);
            txtActor.setText("");
            txtAction.setText("");
            suppressFilterEvents = false;
            paginationBar.resetToFirstPage();
            refreshData();
        });
        rightFilters.add(cboEntityType, "w 165!, h 38!");
        rightFilters.add(txtActor, "w 150:190:, growx, h 38!");
        rightFilters.add(txtAction, "w 180:240:, growx, h 38!");
        rightFilters.add(btnRefresh, "h 38!");

        toolbar.add(btnDetail);
        toolbar.add(new JLabel(), "growx");
        toolbar.add(rightFilters, "growx");
        add(toolbar, "growx, wrap");

        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) showSelectedDetail();
            }
        });
        add(UiUtils.wrapTableInCard(table, "Nhật ký kiểm toán hệ thống (nhấp đúp để xem JSON chi tiết)", paginationBar), "grow");
    }

    public void refreshData() {
        String entityType = cboEntityType.getSelectedIndex() == 0 ? null : (String) cboEntityType.getSelectedItem();
        int reqPage = paginationBar.getCurrentPage();
        int reqSize = paginationBar.getPageSize();
        AsyncTask.run(this, () -> context.getAuditService().searchLogs(
                txtActor.getText(), txtAction.getText(), entityType, null, null, reqPage, reqSize
        ), (PageResult<AuditLog> pageRes) -> {
            displayed = pageRes.items();
            paginationBar.update(pageRes.page(), pageRes.totalElements());
            model.setRowCount(0);
            for (AuditLog log : displayed) {
                model.addRow(new Object[]{
                        UiUtils.formatDateTime(log.createdAt()),
                        log.actorUsername(),
                        log.action(),
                        log.entityType(),
                        log.entityId(),
                        log.oldValueJson() != null ? log.oldValueJson() : "—",
                        log.newValueJson() != null ? log.newValueJson() : "—"
                });
            }
        });
    }

    private void showSelectedDetail() {
        int r = table.getSelectedRow();
        if (r < 0 || r >= displayed.size()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 dòng nhật ký để xem chi tiết.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        AuditLog log = displayed.get(r);
        String detail = "Thời gian: " + UiUtils.formatDateTime(log.createdAt())
                + "\nNgười thực hiện: " + log.actorUsername()
                + "\nHành động: " + log.action()
                + "\nĐối tượng: " + log.entityType() + " #" + log.entityId()
                + "\n\n--- GIÁ TRỊ CŨ (JSON) ---\n" + (log.oldValueJson() != null ? log.oldValueJson() : "(trống)")
                + "\n\n--- GIÁ TRỊ MỚI (JSON) ---\n" + (log.newValueJson() != null ? log.newValueJson() : "(trống)");

        JTextArea area = new JTextArea(detail);
        area.setEditable(false);
        area.setFont(new Font("Consolas", Font.PLAIN, 13));
        area.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        JScrollPane sp = new JScrollPane(area);
        sp.setBorder(BorderFactory.createLineBorder(ThemeManager.BORDER_LIGHT, 1, true));
        StyledDialog.showViewer(this, "Chi tiết Nhật ký Kiểm toán", sp, 660, 460);
    }
}
