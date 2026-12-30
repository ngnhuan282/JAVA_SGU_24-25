package com.loopy.shoestore.ui.shift;

import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.CashShift;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.domain.ShiftStatus;
import com.loopy.shoestore.domain.ShiftSummary;
import com.loopy.shoestore.ui.common.AsyncTask;
import com.loopy.shoestore.ui.common.PaginationBar;
import com.loopy.shoestore.ui.common.StyledDialog;
import com.loopy.shoestore.ui.common.UiUtils;
import com.loopy.shoestore.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;
import java.awt.Font;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Clean White-Card Cashier Shift Management: Open Shift, Live Reconciliation, Close Shift & PDF handover.
 */
public class ShiftPanel extends JPanel {

    private final AppContext context;

    private final JLabel lblCurrentStatus = new JLabel("Đang kiểm tra trạng thái ca...");
    private final JLabel lblLiveStats = new JLabel(" ");
    private final JButton btnOpenShift = UiUtils.toolbarActionButton("Mở ca", "act-add");
    private final JButton btnCloseShift = UiUtils.toolbarActionButton("Chốt ca", "act-check");
    private final JButton btnExportPdf = UiUtils.toolbarActionButton("Xuất PDF", "act-pdf");

    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{"Mã ca", "Thu ngân", "Trạng thái", "Mở lúc", "Đóng lúc", "Đầu ca", "Lý thuyết", "Thực đếm", "Chênh lệch"}, 0
    ) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable table = new JTable(model);
    private final PaginationBar paginationBar = new PaginationBar(15, this::applyFilter);

    private final JComboBox<Object> cboStatus = UiUtils.styleFilterCombo(new JComboBox<>(
            new Object[]{"Tất cả trạng thái", ShiftStatus.OPEN, ShiftStatus.CLOSED}
    ));
    private final JTextField txtSearch = UiUtils.searchField("Tìm mã ca, thu ngân...");
    private CashShift currentOpenShift;
    private List<CashShift> allShifts = List.of();
    private List<CashShift> displayedShifts = List.of();
    private boolean canCreate;
    private boolean canUpdate;
    private boolean suppressFilterEvents = false;

    public ShiftPanel(AppContext context) {
        this.context = context;
        UiUtils.applyCanvasBackground(this);
        setLayout(new MigLayout("insets 16, gap 14, fill", "[grow]", "[][][grow]"));
        initUi();
    }

    private void initUi() {
        SessionContext sc = context.getSessionContext();
        canCreate = sc.hasPermission(AppModule.SHIFT, PermissionAction.CREATE);
        canUpdate = sc.hasPermission(AppModule.SHIFT, PermissionAction.UPDATE);

        // 1. Floating White Action Toolbar Card
        JPanel toolbar = UiUtils.createToolbarCard();
        JPanel leftActions = new JPanel(new MigLayout("insets 0, gap 6", "[][][]"));
        leftActions.setOpaque(false);

        btnOpenShift.setEnabled(canCreate);
        btnCloseShift.setEnabled(canUpdate);
        btnOpenShift.addActionListener(e -> openShiftDialog());
        btnCloseShift.addActionListener(e -> closeShiftDialog());
        btnExportPdf.addActionListener(e -> exportSelectedShiftPdf());

        leftActions.add(btnOpenShift);
        leftActions.add(btnCloseShift);
        leftActions.add(btnExportPdf);

        JPanel rightFilters = new JPanel(new MigLayout("insets 0, gap 8, fillx", "[][grow][]"));
        rightFilters.setOpaque(false);
        cboStatus.addActionListener(e -> { if (!suppressFilterEvents) { paginationBar.resetToFirstPage(); applyFilter(); } });
        txtSearch.addActionListener(e -> { paginationBar.resetToFirstPage(); applyFilter(); });
        JButton btnRefresh = UiUtils.refreshButton();
        btnRefresh.addActionListener(e -> {
            suppressFilterEvents = true;
            txtSearch.setText("");
            cboStatus.setSelectedIndex(0);
            suppressFilterEvents = false;
            paginationBar.resetToFirstPage();
            refreshData();
        });
        rightFilters.add(cboStatus, "w 150!, h 38!");
        rightFilters.add(txtSearch, "w 180:240:, growx, h 38!");
        rightFilters.add(btnRefresh, "h 38!");

        toolbar.add(leftActions);
        toolbar.add(new JLabel(), "growx");
        toolbar.add(rightFilters, "growx");
        add(toolbar, "growx, wrap");

        // 2. Live Active Shift Status Banner Card
        JPanel statusCard = UiUtils.createCard(new MigLayout("insets 14 18 14 18, wrap 1, fillx", "[grow, fill]", "[]6[]"));
        lblCurrentStatus.setFont(new Font("Segoe UI", Font.BOLD, 15));
        lblLiveStats.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        lblLiveStats.setForeground(ThemeManager.TEXT_SECONDARY);
        statusCard.add(lblCurrentStatus);
        statusCard.add(lblLiveStats);
        add(statusCard, "growx, wrap");

        // 3. History Table Card (double-click row to inspect shift summary)
        UiUtils.onDoubleClick(table, this::showSelectedShiftDetail);
        add(UiUtils.wrapTableInCard(table, "Lịch sử ca làm việc & đối soát két tiền (nhấp đúp dòng để xem chi tiết)", paginationBar), "grow");
    }

    private void showSelectedShiftDetail() {
        int row = table.getSelectedRow();
        if (row < 0 || row >= displayedShifts.size()) return;
        CashShift selected = displayedShifts.get(row);
        AsyncTask.run(this, () -> context.getShiftService().getShiftSummary(selected.id()), summary -> {
            CashShift s = summary.shift();
            JPanel box = new JPanel(new MigLayout("insets 14 18 14 18, gap 10, wrap 2, fillx", "[][right, grow]"));
            box.setBackground(ThemeManager.CANVAS_BG);
            box.add(new JLabel("Mã ca:")); box.add(boldLabel(s.shiftCode(), ThemeManager.TEXT_PRIMARY));
            box.add(new JLabel("Thu ngân:")); box.add(boldLabel(s.employeeName(), ThemeManager.TEXT_PRIMARY));
            box.add(new JLabel("Trạng thái:")); box.add(boldLabel(s.status() == ShiftStatus.OPEN ? "Đang mở" : "Đã chốt", ThemeManager.BRAND_PRIMARY));
            box.add(new JLabel("Mở ca lúc:")); box.add(boldLabel(UiUtils.formatDateTime(s.openedAt()), ThemeManager.TEXT_PRIMARY));
            box.add(new JLabel("Đóng ca lúc:")); box.add(boldLabel(UiUtils.formatDateTime(s.closedAt()), ThemeManager.TEXT_PRIMARY));
            box.add(new JLabel("Đơn hoàn thành / hủy:")); box.add(boldLabel(summary.completedOrders() + " / " + summary.cancelledOrders(), ThemeManager.TEXT_PRIMARY));
            box.add(new JLabel("Tiền mặt đầu ca:")); box.add(boldLabel(UiUtils.formatVnd(s.openingCash()), ThemeManager.TEXT_PRIMARY));
            box.add(new JLabel("Doanh thu tiền mặt:")); box.add(boldLabel(UiUtils.formatVnd(summary.cashSales()), ThemeManager.SUCCESS_GREEN));
            box.add(new JLabel("Doanh thu chuyển khoản:")); box.add(boldLabel(UiUtils.formatVnd(summary.bankTransferSales()), ThemeManager.TEXT_PRIMARY));
            box.add(new JLabel("Doanh thu thẻ:")); box.add(boldLabel(UiUtils.formatVnd(summary.cardSales()), ThemeManager.TEXT_PRIMARY));
            box.add(new JLabel("Tiền mặt lý thuyết trong két:")); box.add(boldLabel(UiUtils.formatVnd(summary.expectedCash()), ThemeManager.BRAND_PRIMARY));
            box.add(new JLabel("Tiền mặt thực đếm:")); box.add(boldLabel(s.actualCash() != null ? UiUtils.formatVnd(s.actualCash()) : "Chưa chốt", ThemeManager.TEXT_PRIMARY));
            box.add(new JLabel("Chênh lệch két:")); box.add(boldLabel(s.variance() != null ? UiUtils.formatVnd(s.variance()) : "—", ThemeManager.TEXT_PRIMARY));
            StyledDialog.showViewer(this, "Chi tiết ca thu ngân " + s.shiftCode(), box, 520, 480);
        });
    }

    public void refreshData() {
        AsyncTask.run(this, () -> {
            CashShift open = context.getShiftService().getCurrentOpenShift().orElse(null);
            ShiftSummary openSummary = open != null ? context.getShiftService().getShiftSummary(open.id()) : null;
            List<CashShift> history = context.getShiftService().searchShifts(null, null, null, null, 0, 100).items();
            return new Object[]{open, openSummary, history};
        }, res -> {
            currentOpenShift = (CashShift) res[0];
            ShiftSummary summary = (ShiftSummary) res[1];
            @SuppressWarnings("unchecked")
            List<CashShift> history = (List<CashShift>) res[2];
            allShifts = history;

            if (currentOpenShift != null && summary != null) {
                lblCurrentStatus.setText("● CA ĐANG MỞ: " + currentOpenShift.shiftCode()
                        + "  —  Mở lúc " + UiUtils.formatDateTime(currentOpenShift.openedAt()));
                lblCurrentStatus.setForeground(ThemeManager.SUCCESS_GREEN);
                lblLiveStats.setText(String.format(
                        "Đầu ca: %s   •   Thu tiền mặt: %s   •   Chuyển khoản: %s   •   Thẻ: %s   •   Lý thuyết trong két: %s (%d đơn)",
                        UiUtils.formatVnd(currentOpenShift.openingCash()),
                        UiUtils.formatVnd(summary.cashSales()),
                        UiUtils.formatVnd(summary.bankTransferSales()),
                        UiUtils.formatVnd(summary.cardSales()),
                        UiUtils.formatVnd(summary.expectedCash()),
                        summary.completedOrders()
                ));
                btnOpenShift.setEnabled(false);
                btnCloseShift.setEnabled(canUpdate);
            } else {
                lblCurrentStatus.setText("○ Chưa có ca thu ngân nào đang mở");
                lblCurrentStatus.setForeground(ThemeManager.WARNING_AMBER);
                lblLiveStats.setText("Nhấn 'MỞ CA' trên thanh công cụ để nhập tiền mặt đầu ca trước khi bắt đầu bán hàng.");
                btnOpenShift.setEnabled(canCreate);
                btnCloseShift.setEnabled(false);
            }

            applyFilter();
        });
    }

    private void applyFilter() {
        ShiftStatus filterStatus = cboStatus.getSelectedItem() instanceof ShiftStatus st ? st : null;
        String kw = txtSearch.getText().trim().toLowerCase(Locale.ROOT);

        List<CashShift> filtered = allShifts.stream()
                .filter(s -> filterStatus == null || s.status() == filterStatus)
                .filter(s -> kw.isEmpty()
                        || s.shiftCode().toLowerCase(Locale.ROOT).contains(kw)
                        || s.employeeName().toLowerCase(Locale.ROOT).contains(kw))
                .toList();

        displayedShifts = paginationBar.sliceList(filtered);
        model.setRowCount(0);
        for (CashShift s : displayedShifts) {
            model.addRow(new Object[]{
                    s.shiftCode(),
                    s.employeeName(),
                    s.status() == ShiftStatus.OPEN ? "Đang mở" : "Đã chốt",
                    UiUtils.formatDateTime(s.openedAt()),
                    UiUtils.formatDateTime(s.closedAt()),
                    UiUtils.formatVnd(s.openingCash()),
                    s.expectedCash() != null ? UiUtils.formatVnd(s.expectedCash()) : "—",
                    s.actualCash() != null ? UiUtils.formatVnd(s.actualCash()) : "—",
                    s.variance() != null ? UiUtils.formatVnd(s.variance()) : "—"
            });
        }
    }

    private void openShiftDialog() {
        JTextField txtOpening = new JTextField("2000000");
        JTextField txtNote = new JTextField();
        JPanel form = new JPanel(new MigLayout("insets 0, gap 14, wrap 1, fillx", "[grow, fill]"));
        form.add(StyledDialog.fieldGroup("Tiền mặt đầu ca (VNĐ)", txtOpening));
        form.add(StyledDialog.fieldGroup("Ghi chú mở ca", txtNote));

        if (!StyledDialog.showConfirmForm(this, "Mở ca thu ngân mới", form, "Xác nhận mở ca", "Huỷ bỏ", 440)) {
            return;
        }
        try {
            BigDecimal opening = UiUtils.parseMoneyField(txtOpening.getText(), "Tiền mặt đầu ca");
            AsyncTask.run(this,
                    () -> context.getShiftService().openShift(opening, txtNote.getText()),
                    shift -> {
                        JOptionPane.showMessageDialog(this, "Mở ca thành công: " + shift.shiftCode(), "Thành công", JOptionPane.INFORMATION_MESSAGE);
                        refreshData();
                    });
        } catch (Exception ex) {
            AsyncTask.handleError(this, ex);
        }
    }

    private void closeShiftDialog() {
        if (currentOpenShift == null) return;
        AsyncTask.run(this, () -> context.getShiftService().getShiftSummary(currentOpenShift.id()), summary -> {
            JTextField txtActual = new JTextField(summary.expectedCash().toBigInteger().toString());
            JTextField txtNote = new JTextField();

            JPanel infoGrid = new JPanel(new MigLayout("insets 12 16 12 16, gap 8, wrap 2, fillx", "[][right, grow]"));
            infoGrid.setBackground(ThemeManager.CANVAS_BG);
            infoGrid.add(new JLabel("Mã ca:"));
            infoGrid.add(boldLabel(summary.shift().shiftCode(), ThemeManager.TEXT_PRIMARY));
            infoGrid.add(new JLabel("Tiền mặt đầu ca:"));
            infoGrid.add(boldLabel(UiUtils.formatVnd(summary.shift().openingCash()), ThemeManager.TEXT_PRIMARY));
            infoGrid.add(new JLabel("Thu tiền mặt trong ca:"));
            infoGrid.add(boldLabel(UiUtils.formatVnd(summary.cashSales()), ThemeManager.SUCCESS_GREEN));
            infoGrid.add(new JLabel("Thu chuyển khoản / thẻ:"));
            infoGrid.add(boldLabel(UiUtils.formatVnd(summary.bankTransferSales().add(summary.cardSales())), ThemeManager.TEXT_PRIMARY));
            infoGrid.add(new JLabel("Tiền mặt LÝ THUYẾT trong két:"));
            infoGrid.add(boldLabel(UiUtils.formatVnd(summary.expectedCash()), ThemeManager.BRAND_PRIMARY));

            JPanel form = new JPanel(new MigLayout("insets 0, gap 14, wrap 1, fillx", "[grow, fill]"));
            form.add(infoGrid, "growx");
            form.add(StyledDialog.fieldGroup("Tiền mặt THỰC ĐẾM trong két (VNĐ)", txtActual));
            form.add(StyledDialog.fieldGroup("Ghi chú bàn giao ca", txtNote));

            if (!StyledDialog.showConfirmForm(this, "Chốt ca & Đối soát két tiền", form, "Xác nhận chốt ca", "Huỷ bỏ", 500)) {
                return;
            }
            try {
                BigDecimal actual = UiUtils.parseMoneyField(txtActual.getText(), "Tiền mặt thực đếm");
                AsyncTask.run(this,
                        () -> context.getShiftService().closeShift(currentOpenShift.id(), actual, txtNote.getText()),
                        closed -> {
                            refreshData();
                            int choice = JOptionPane.showConfirmDialog(
                                    this,
                                    "Chốt ca " + closed.shift().shiftCode() + " thành công!\nChênh lệch két: "
                                            + UiUtils.formatVnd(closed.shift().variance())
                                            + "\n\nBạn có muốn xuất Phiếu bàn giao ca PDF không?",
                                    "Chốt ca thành công",
                                    JOptionPane.YES_NO_OPTION
                            );
                            if (choice == JOptionPane.YES_OPTION) {
                                exportShiftPdf(closed);
                            }
                        });
            } catch (Exception ex) {
                AsyncTask.handleError(this, ex);
            }
        });
    }

    private static JLabel boldLabel(String text, java.awt.Color color) {
        JLabel l = new JLabel(text);
        l.setFont(new Font("Segoe UI", Font.BOLD, 13));
        l.setForeground(color);
        return l;
    }

    private void exportSelectedShiftPdf() {
        int row = table.getSelectedRow();
        if (row < 0 || row >= displayedShifts.size()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn 1 ca trong bảng lịch sử để xuất PDF.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        CashShift selected = displayedShifts.get(row);
        AsyncTask.run(this, () -> context.getShiftService().getShiftSummary(selected.id()), this::exportShiftPdf);
    }

    private void exportShiftPdf(ShiftSummary summary) {
        Path out = UiUtils.chooseSaveFile(this, summary.shift().shiftCode() + ".pdf", "PDF Document (*.pdf)", "pdf");
        if (out == null) return;
        AsyncTask.runVoid(this,
                () -> context.getPdfReportService().exportShiftReport(summary, out),
                () -> UiUtils.openFileInDesktop(this, out));
    }
}
