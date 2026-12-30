package com.loopy.shoestore.ui.dashboard;

import com.github.lgooddatepicker.components.DatePicker;
import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.domain.DashboardKpi;
import com.loopy.shoestore.domain.ProductVariant;
import com.loopy.shoestore.domain.RevenuePoint;
import com.loopy.shoestore.domain.TopSellingProduct;
import com.loopy.shoestore.ui.common.AsyncTask;
import com.loopy.shoestore.ui.common.UiUtils;
import com.loopy.shoestore.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;
import org.jfree.chart.ChartFactory;
import org.jfree.chart.ChartPanel;
import org.jfree.chart.JFreeChart;
import org.jfree.chart.plot.CategoryPlot;
import org.jfree.chart.plot.PlotOrientation;
import org.jfree.chart.renderer.category.BarRenderer;
import org.jfree.chart.renderer.category.StandardBarPainter;
import org.jfree.data.category.DefaultCategoryDataset;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Clean White-Card Analytics Dashboard:
 * - 4 live KPI cards with crisp vector SVG badges
 * - Floating filter bar + flat modern JFreeChart (Revenue vs Gross Profit)
 * - Top 5 Best-Selling Shoes & Low-Stock Alerts tables
 */
public class DashboardPanel extends JPanel {

    private final AppContext context;

    private final JLabel lblRevValue = new JLabel("—");
    private final JLabel lblRevSub = new JLabel(" ");
    private final JLabel lblProfitValue = new JLabel("—");
    private final JLabel lblProfitSub = new JLabel(" ");
    private final JLabel lblStockValue = new JLabel("—");
    private final JLabel lblStockSub = new JLabel(" ");
    private final JLabel lblAlertValue = new JLabel("—");
    private final JLabel lblAlertSub = new JLabel(" ");

    private final JComboBox<String> cboMode = new JComboBox<>(new String[]{"Theo ngày", "Theo tháng trong năm"});
    private final JLabel lblFrom = label("Từ:");
    private final DatePicker dpFrom = UiUtils.createDatePicker(LocalDate.now().minusDays(14));
    private final JLabel lblTo = label("Đến:");
    private final DatePicker dpTo = UiUtils.createDatePicker(LocalDate.now());
    private final JLabel lblYear = label("Năm:");
    private final JComboBox<Integer> cboYear = new JComboBox<>();
    private final JPanel chartHost = new JPanel(new BorderLayout());

    private final DefaultTableModel topModel = new DefaultTableModel(
            new Object[]{"Mã SP", "Mẫu giày", "Thương hiệu", "Đã bán", "Doanh thu", "Lợi nhuận gộp"}, 0
    ) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final DefaultTableModel lowStockModel = new DefaultTableModel(
            new Object[]{"SKU", "Mẫu giày", "Màu / Size", "Tồn kho", "Tối thiểu"}, 0
    ) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };

    private List<RevenuePoint> currentPoints = List.of();

    public DashboardPanel(AppContext context) {
        this.context = context;
        UiUtils.applyCanvasBackground(this);
        setLayout(new MigLayout("insets 12 16 12 16, gap 10, fill", "[grow, fill]", "[][][grow 50, fill][grow 50, fill]"));
        initUi();
    }

    private void initUi() {
        // 1. 4 Executive KPI Cards
        JPanel kpiRow = new JPanel(new MigLayout("insets 0, gap 12, fillx", "[grow, fill][grow, fill][grow, fill][grow, fill]"));
        kpiRow.setOpaque(false);
        kpiRow.add(UiUtils.createKpiCard("DOANH THU THÁNG NÀY", lblRevValue, lblRevSub, ThemeManager.BRAND_PRIMARY, "kpi-revenue"));
        kpiRow.add(UiUtils.createKpiCard("LỢI NHUẬN GỘP THÁNG NÀY", lblProfitValue, lblProfitSub, ThemeManager.SUCCESS_GREEN, "kpi-profit"));
        kpiRow.add(UiUtils.createKpiCard("TỔNG TỒN KHO", lblStockValue, lblStockSub, new Color(109, 40, 217), "kpi-stock"));
        kpiRow.add(UiUtils.createKpiCard("SẮP HẾT HÀNG", lblAlertValue, lblAlertSub, ThemeManager.WARNING_AMBER, "kpi-alert"));
        add(kpiRow, "growx, wmin 0, wrap");

        // 2. Clean White Filter Card
        cboYear.addItem(LocalDate.now().getYear());

        JPanel filterCard = UiUtils.createCard(new MigLayout("insets 8 14 8 14, gap 8, fillx, hidemode 3", "[][][][][][][][][grow][][][]"));
        UiUtils.styleFilterCombo(cboMode);
        UiUtils.styleFilterCombo(cboYear);
        cboMode.addActionListener(e -> toggleFilterControls());

        JButton btnFilter = UiUtils.primaryButton("Lọc báo cáo", "act-search");
        btnFilter.addActionListener(e -> loadChartAndTables());
        JButton btnExport = UiUtils.outlineButton("Xuất Excel", "act-excel-export");
        btnExport.addActionListener(e -> exportRevenueExcel());
        JButton btnRefresh = UiUtils.refreshButton();
        btnRefresh.addActionListener(e -> refreshData());

        filterCard.add(label("Chế độ:"));
        filterCard.add(cboMode, "w 165!, h 36!");
        filterCard.add(lblFrom);
        filterCard.add(dpFrom, "w 146!, h 36!");
        filterCard.add(lblTo);
        filterCard.add(dpTo, "w 146!, h 36!");
        filterCard.add(lblYear);
        filterCard.add(cboYear, "w 86!, h 36!");
        filterCard.add(new JLabel(), "growx");
        filterCard.add(btnFilter, "h 36!");
        filterCard.add(btnExport, "h 36!");
        filterCard.add(btnRefresh, "h 36!");
        add(filterCard, "growx, wmin 0, wrap");

        // 3. White Chart Card (bounded preferred height so bottom 2 tables always display >= 5 rows)
        JPanel chartCard = UiUtils.createCard(new BorderLayout());
        JPanel chartHeader = new JPanel(new BorderLayout());
        chartHeader.setOpaque(false);
        chartHeader.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, ThemeManager.BORDER_LIGHT),
                BorderFactory.createEmptyBorder(9, 16, 8, 16)
        ));
        JLabel lblChartTitle = new JLabel("Biểu đồ Doanh thu & Lợi nhuận gộp (VNĐ)");
        lblChartTitle.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lblChartTitle.setForeground(ThemeManager.BRAND_TEXT_NAVY);
        chartHeader.add(lblChartTitle, BorderLayout.WEST);

        chartHost.setOpaque(false);
        chartHost.setPreferredSize(new Dimension(0, 260));
        chartHost.setMinimumSize(new Dimension(0, 195));
        chartHost.setBorder(BorderFactory.createEmptyBorder(6, 12, 8, 12));
        chartCard.add(chartHeader, BorderLayout.NORTH);
        chartCard.add(chartHost, BorderLayout.CENTER);
        add(chartCard, "grow, h 230:295:360, wmin 0, wrap");

        // 4. Bottom Split Cards: Top Selling & Low Stock (guaranteed >= 5 visible rows)
        JPanel bottom = new JPanel(new MigLayout("insets 0, gap 12, fill", "[56%, grow, fill][44%, grow, fill]", "[grow]"));
        bottom.setOpaque(false);

        JTable tblTop = new JTable(topModel);
        JTable tblLow = new JTable(lowStockModel);

        JPanel topCard = UiUtils.wrapTableInCard(tblTop, "Top 5 mẫu giày bán chạy");
        JPanel lowCard = UiUtils.wrapTableInCard(tblLow, "Biến thể giày sắp hết hàng (Cần nhập thêm)");

        tblTop.setRowHeight(33);
        tblTop.getColumnModel().getColumn(0).setPreferredWidth(64);
        tblTop.getColumnModel().getColumn(1).setPreferredWidth(155);
        tblTop.getColumnModel().getColumn(2).setPreferredWidth(92);
        tblTop.getColumnModel().getColumn(3).setPreferredWidth(58);
        tblTop.getColumnModel().getColumn(4).setPreferredWidth(102);
        tblTop.getColumnModel().getColumn(5).setPreferredWidth(106);

        tblLow.setRowHeight(33);
        tblLow.getColumnModel().getColumn(0).setPreferredWidth(132);
        tblLow.getColumnModel().getColumn(1).setPreferredWidth(140);
        tblLow.getColumnModel().getColumn(2).setPreferredWidth(80);
        tblLow.getColumnModel().getColumn(3).setPreferredWidth(60);
        tblLow.getColumnModel().getColumn(4).setPreferredWidth(68);

        bottom.add(topCard, "grow, wmin 0");
        bottom.add(lowCard, "grow, wmin 0");
        add(bottom, "grow, h 250::, wmin 0");

        toggleFilterControls();
    }

    private static JLabel label(String text) {
        JLabel l = new JLabel(text);
        l.setFont(new Font("Segoe UI", Font.BOLD, 12));
        l.setForeground(ThemeManager.TEXT_SECONDARY);
        return l;
    }

    private void toggleFilterControls() {
        boolean daily = cboMode.getSelectedIndex() == 0;
        lblFrom.setVisible(daily);
        dpFrom.setVisible(daily);
        lblTo.setVisible(daily);
        dpTo.setVisible(daily);
        lblYear.setVisible(!daily);
        cboYear.setVisible(!daily);
        revalidate();
        repaint();
    }

    public void refreshData() {
        AsyncTask.run(this, () -> {
            DashboardKpi kpi = context.getReportService().getDashboardKpi();
            List<Integer> years = context.getReportService().getAvailableYears();
            List<ProductVariant> lowStock = context.getCatalogService().listLowStockVariants();
            return new Object[]{kpi, years, lowStock};
        }, res -> {
            DashboardKpi kpi = (DashboardKpi) res[0];
            @SuppressWarnings("unchecked")
            List<Integer> years = (List<Integer>) res[1];
            @SuppressWarnings("unchecked")
            List<ProductVariant> lowStock = (List<ProductVariant>) res[2];

            lblRevValue.setText(UiUtils.formatVnd(kpi.monthRevenue()));
            lblRevSub.setText("Hôm nay: " + UiUtils.formatVnd(kpi.todayRevenue()) + " (" + kpi.todayOrders() + " đơn)");

            lblProfitValue.setText(UiUtils.formatVnd(kpi.monthGrossProfit()));
            lblProfitSub.setText("Đơn tháng: " + kpi.monthOrders() + "  •  Khách hàng: " + kpi.activeCustomerCount());

            lblStockValue.setText(kpi.totalStockUnits() + " đôi (" + kpi.activeSkuCount() + " SKU)");
            lblStockSub.setText("Giá trị vốn: " + UiUtils.formatVnd(kpi.inventoryCostValue()));

            lblAlertValue.setText(kpi.lowStockSkuCount() + " SKU");
            lblAlertSub.setText(kpi.lowStockSkuCount() > 0 ? "Cần bổ sung kho sớm" : "Tồn kho ổn định");

            Integer prevSelected = (Integer) cboYear.getSelectedItem();
            cboYear.removeAllItems();
            for (Integer y : years) {
                cboYear.addItem(y);
            }
            if (prevSelected != null && years.contains(prevSelected)) {
                cboYear.setSelectedItem(prevSelected);
            }

            lowStockModel.setRowCount(0);
            for (ProductVariant v : lowStock) {
                lowStockModel.addRow(new Object[]{
                        v.sku(), v.productName(), v.color() + " / " + v.size(), v.stockQuantity(), v.minStockThreshold()
                });
            }

            loadChartAndTables();
        });
    }

    private void loadChartAndTables() {
        boolean daily = cboMode.getSelectedIndex() == 0;
        LocalDate from = dpFrom.getDate() != null ? dpFrom.getDate() : LocalDate.now().minusDays(14);
        LocalDate to = dpTo.getDate() != null ? dpTo.getDate() : LocalDate.now();
        int year = cboYear.getSelectedItem() != null ? (Integer) cboYear.getSelectedItem() : LocalDate.now().getYear();

        AsyncTask.run(this, () -> {
            List<RevenuePoint> points = daily
                    ? context.getReportService().getDailyRevenue(from, to)
                    : context.getReportService().getMonthlyRevenue(year);
            LocalDate topFrom = daily ? from : LocalDate.of(year, 1, 1);
            LocalDate topTo = daily ? to : LocalDate.of(year, 12, 31);
            List<TopSellingProduct> top = context.getReportService().getTopSellingProducts(topFrom, topTo, 5);
            return new Object[]{points, top};
        }, res -> {
            @SuppressWarnings("unchecked")
            List<RevenuePoint> points = (List<RevenuePoint>) res[0];
            @SuppressWarnings("unchecked")
            List<TopSellingProduct> top = (List<TopSellingProduct>) res[1];
            currentPoints = points;

            renderChart(points, daily ? "" : "Năm " + year);

            topModel.setRowCount(0);
            for (TopSellingProduct p : top) {
                topModel.addRow(new Object[]{
                        p.productCode(), p.productName(), p.brandName(), p.unitsSold(),
                        UiUtils.formatVnd(p.revenue()), UiUtils.formatVnd(p.grossProfit())
                });
            }
        });
    }

    private void renderChart(List<RevenuePoint> points, String title) {
        DefaultCategoryDataset dataset = new DefaultCategoryDataset();
        for (RevenuePoint pt : points) {
            dataset.addValue(pt.revenue(), "Doanh thu", pt.label());
            dataset.addValue(pt.grossProfit(), "Lợi nhuận gộp", pt.label());
        }
        JFreeChart chart = ChartFactory.createBarChart(
                title, null, "VNĐ", dataset, PlotOrientation.VERTICAL, true, true, false
        );
        chart.setBackgroundPaint(Color.WHITE);
        CategoryPlot plot = chart.getCategoryPlot();
        plot.setBackgroundPaint(Color.WHITE);
        plot.setOutlineVisible(false);
        plot.setRangeGridlinePaint(ThemeManager.TABLE_GRID);
        BarRenderer renderer = (BarRenderer) plot.getRenderer();
        renderer.setBarPainter(new StandardBarPainter());
        renderer.setSeriesPaint(0, ThemeManager.BRAND_BUTTON);
        renderer.setSeriesPaint(1, ThemeManager.SUCCESS_GREEN);
        renderer.setShadowVisible(false);
        renderer.setMaximumBarWidth(0.12);

        ChartPanel cp = new ChartPanel(chart);
        cp.setPreferredSize(new Dimension(0, 260));
        cp.setMinimumSize(new Dimension(0, 195));
        cp.setBackground(Color.WHITE);
        chartHost.removeAll();
        chartHost.add(cp, BorderLayout.CENTER);
        chartHost.revalidate();
        chartHost.repaint();
    }

    private void exportRevenueExcel() {
        Path out = UiUtils.chooseSaveFile(this, "BaoCaoDoanhThu.xlsx", "Excel Workbook (*.xlsx)", "xlsx");
        if (out == null) return;

        List<String> headers = List.of("Thời gian", "Số đơn", "Doanh thu (VNĐ)", "Giá vốn (VNĐ)", "Lợi nhuận gộp (VNĐ)", "Chi phí nhập kho (VNĐ)");
        List<List<Object>> rows = new ArrayList<>();
        for (RevenuePoint pt : currentPoints) {
            rows.add(List.of(pt.label(), pt.orderCount(), pt.revenue(), pt.cogs(), pt.grossProfit(), pt.importExpense()));
        }
        AsyncTask.runVoid(this,
                () -> context.getExcelService().exportTable("DoanhThu", headers, rows, out),
                () -> UiUtils.openFileInDesktop(this, out));
    }
}
