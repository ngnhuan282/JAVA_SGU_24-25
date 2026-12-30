package com.loopy.shoestore.ui.common;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.extras.FlatSVGIcon;
import com.github.lgooddatepicker.components.DatePicker;
import com.github.lgooddatepicker.components.DatePickerSettings;
import com.loopy.shoestore.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reusable Swing UI component kit featuring HiDPI vector SVG icons ({@link FlatSVGIcon}),
 * anti-aliased rounded white cards, vertical toolbar action buttons, and clean table styling.
 */
public final class UiUtils {

    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final Map<String, FlatSVGIcon> SVG_CACHE = new ConcurrentHashMap<>();

    private UiUtils() {
    }

    // -------------------------------------------------------------------------
    // Formatting helpers
    // -------------------------------------------------------------------------

    public static String formatVnd(BigDecimal amount) {
        if (amount == null) {
            return "0đ";
        }
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.of("vi", "VN"));
        symbols.setGroupingSeparator('.');
        DecimalFormat df = new DecimalFormat("#,##0", symbols);
        return df.format(amount) + "đ";
    }

    public static String formatDateTime(LocalDateTime dt) {
        return dt == null ? "—" : dt.format(DT_FMT);
    }

    // -------------------------------------------------------------------------
    // Crisp Vector SVG Icon Loader (zero pixelation at any DPI)
    // -------------------------------------------------------------------------

    public static FlatSVGIcon svgIcon(String name, int size) {
        return svgIcon(name, size, size);
    }

    public static FlatSVGIcon svgIcon(String name, int width, int height) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String normalized = name.startsWith("svg/") ? name : "svg/" + name;
        if (!normalized.endsWith(".svg")) {
            normalized += ".svg";
        }
        final String path = normalized;
        String key = path + "@" + width + "x" + height;
        return SVG_CACHE.computeIfAbsent(key, k -> new FlatSVGIcon(path, width, height, UiUtils.class.getClassLoader()));
    }

    // -------------------------------------------------------------------------
    // Surfaces & Rounded White Cards
    // -------------------------------------------------------------------------

    /**
     * Anti-aliased pure white rounded card with a crisp 1px light slate hairline border.
     */
    public static JPanel createCard(LayoutManager layout) {
        JPanel card = new JPanel(layout) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                g2.setColor(getBackground());
                g2.fillRoundRect(0, 0, w - 1, h - 1, 16, 16);
                g2.setColor(ThemeManager.BORDER_LIGHT);
                g2.drawRoundRect(0, 0, w - 1, h - 1, 16, 16);
                g2.dispose();
            }
        };
        card.setOpaque(false);
        card.setBackground(ThemeManager.SURFACE_BG);
        return card;
    }

    /**
     * Top toolbar card hosting vertical icon-over-label action buttons on the left
     * and search/filter/refresh controls on the right.
     */
    public static JPanel createToolbarCard() {
        return createCard(new MigLayout("insets 10 16 10 16, gap 12, fillx", "[][grow][]", "[]"));
    }

    /**
     * Wraps a styled {@link JTable} inside a borderless scroll pane inside a clean white rounded card.
     */
    public static JPanel wrapTableInCard(JTable table) {
        return wrapTableInCard(table, null, null);
    }

    public static JPanel wrapTableInCard(JTable table, String sectionTitle) {
        return wrapTableInCard(table, sectionTitle, null);
    }

    public static JPanel wrapTableInCard(JTable table, String sectionTitle, PaginationBar paginationBar) {
        styleTable(table);
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Color.WHITE);

        JPanel card = createCard(new BorderLayout());
        if (sectionTitle != null && !sectionTitle.isBlank()) {
            JPanel header = new JPanel(new BorderLayout());
            header.setOpaque(false);
            header.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, ThemeManager.BORDER_LIGHT),
                    BorderFactory.createEmptyBorder(11, 16, 10, 16)
            ));
            JLabel lbl = new JLabel(sectionTitle);
            lbl.setFont(new Font("Segoe UI", Font.BOLD, 13));
            lbl.setForeground(ThemeManager.BRAND_TEXT_NAVY);
            header.add(lbl, BorderLayout.WEST);
            card.add(header, BorderLayout.NORTH);
            card.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
        } else {
            card.setBorder(BorderFactory.createEmptyBorder(6, 6, 2, 6));
        }
        card.add(scroll, BorderLayout.CENTER);
        if (paginationBar != null) {
            card.add(paginationBar, BorderLayout.SOUTH);
        }
        return card;
    }

    // -------------------------------------------------------------------------
    // Buttons (Action Toolbar, Primary CTA, Coral Cancel, Outlined, Refresh)
    // -------------------------------------------------------------------------

    /**
     * Signature vertical icon-over-label toolbar action button (e.g. THÊM, SỬA, XÓA, XUẤT EXCEL).
     */
    public static JButton toolbarActionButton(String label, String svgName) {
        JButton btn = new JButton(label.toUpperCase());
        btn.setIcon(svgIcon(svgName, 34));
        btn.setHorizontalAlignment(SwingConstants.CENTER);
        btn.setHorizontalTextPosition(SwingConstants.CENTER);
        btn.setVerticalTextPosition(SwingConstants.BOTTOM);
        btn.setIconTextGap(6);
        btn.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btn.setForeground(ThemeManager.BRAND_TEXT_NAVY);
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.putClientProperty(FlatClientProperties.STYLE,
                "arc: 12; background: #FFFFFF; hoverBackground: #ECF6FF; pressedBackground: #D6EDFF; "
                        + "disabledBackground: #FFFFFF; borderWidth: 0; focusWidth: 0; margin: 6,10,6,10");
        btn.setMinimumSize(new Dimension(72, 64));
        return btn;
    }

    public static JButton primaryButton(String text) {
        return primaryButton(text, null);
    }

    public static JButton primaryButton(String text, String svgName) {
        JButton btn = new JButton(text);
        btn.setBackground(ThemeManager.BRAND_BUTTON);
        btn.setForeground(Color.WHITE);
        btn.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btn.setFocusPainted(false);
        btn.setBorderPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.putClientProperty(FlatClientProperties.STYLE, "arc: 10; hoverBackground: #187EC7; pressedBackground: #1266AF");
        applySvgIcon(btn, svgName, 17);
        return btn;
    }

    public static JButton dangerButton(String text) {
        return dangerButton(text, null);
    }

    public static JButton dangerButton(String text, String svgName) {
        JButton btn = new JButton(text);
        btn.setBackground(ThemeManager.DANGER_RED);
        btn.setForeground(Color.WHITE);
        btn.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btn.setFocusPainted(false);
        btn.setBorderPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.putClientProperty(FlatClientProperties.STYLE, "arc: 10; hoverBackground: #D14747; pressedBackground: #B83A3A");
        applySvgIcon(btn, svgName, 17);
        return btn;
    }

    public static JButton outlineButton(String text, String svgName) {
        JButton btn = new JButton(text);
        btn.setBackground(Color.WHITE);
        btn.setForeground(ThemeManager.TEXT_PRIMARY);
        btn.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.putClientProperty(FlatClientProperties.STYLE,
                "arc: 10; background: #FFFFFF; hoverBackground: #F1F5F9; borderColor: #CBD5E1; borderWidth: 1");
        applySvgIcon(btn, svgName, 17);
        return btn;
    }

    public static JButton refreshButton() {
        JButton btn = outlineButton("Làm mới", "act-refresh");
        btn.setPreferredSize(new Dimension(116, 38));
        return btn;
    }

    public static JTextField searchField(String placeholder) {
        JTextField field = new JTextField();
        field.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, placeholder);
        field.putClientProperty(FlatClientProperties.TEXT_FIELD_SHOW_CLEAR_BUTTON, true);
        field.putClientProperty(FlatClientProperties.TEXT_FIELD_LEADING_ICON, svgIcon("act-search", 16));
        field.putClientProperty(FlatClientProperties.STYLE, "arc: 10; margin: 0,8,0,8");
        return field;
    }

    /**
     * Styles a dropdown filter JComboBox with crisp rounded white appearance matching modern desktop suites.
     */
    public static <T> javax.swing.JComboBox<T> styleFilterCombo(javax.swing.JComboBox<T> combo) {
        combo.setBackground(Color.WHITE);
        combo.setForeground(ThemeManager.TEXT_PRIMARY);
        combo.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        combo.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        combo.setMinimumSize(new Dimension(0, 34));
        combo.putClientProperty(FlatClientProperties.STYLE,
                "arc: 10; background: #FFFFFF; borderColor: #CBD5E1; buttonBackground: #FFFFFF");
        return combo;
    }

    /**
     * Creates a compact Vietnamese-formatted (dd/MM/yyyy) DatePicker that never clips its calendar button.
     */
    public static DatePicker createDatePicker(LocalDate initialDate) {
        DatePickerSettings settings = new DatePickerSettings(Locale.of("vi", "VN"));
        settings.setFormatForDatesCommonEra("dd/MM/yyyy");
        settings.setFormatForDatesBeforeCommonEra("dd/MM/yyyy");
        settings.setAllowKeyboardEditing(true);
        settings.setFontValidDate(new Font("Segoe UI", Font.PLAIN, 13));
        DatePicker picker = new DatePicker(settings);
        if (initialDate != null) {
            picker.setDate(initialDate);
        }
        picker.getComponentDateTextField().setFont(new Font("Segoe UI", Font.PLAIN, 13));
        return picker;
    }

    public static void applySvgIcon(JButton btn, String svgName, int size) {
        if (svgName == null || svgName.isBlank()) {
            return;
        }
        Icon icon = svgIcon(svgName, size);
        if (icon != null) {
            btn.setIcon(icon);
            btn.setIconTextGap(8);
        }
    }

    // -------------------------------------------------------------------------
    // Clean Table Styling
    // -------------------------------------------------------------------------

    public static void styleTable(JTable table) {
        table.setRowHeight(38);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);
        table.setShowHorizontalLines(true);
        table.setShowVerticalLines(false);
        table.setGridColor(ThemeManager.TABLE_GRID);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setBackground(Color.WHITE);
        table.setForeground(ThemeManager.TEXT_PRIMARY);
        table.setSelectionBackground(ThemeManager.TABLE_SELECTION_BG);
        table.setSelectionForeground(ThemeManager.TABLE_SELECTION_FG);
        table.setFont(new Font("Segoe UI", Font.PLAIN, 13));

        table.getTableHeader().setPreferredSize(new Dimension(0, 40));
        table.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 13));
        table.getTableHeader().setBackground(ThemeManager.TABLE_HEADER_BG);
        table.getTableHeader().setForeground(ThemeManager.TABLE_HEADER_FG);
        table.getTableHeader().setReorderingAllowed(false);

        DefaultTableCellRenderer cellRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable tbl, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                JLabel lbl = (JLabel) super.getTableCellRendererComponent(tbl, value, isSelected, false, row, column);
                lbl.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
                if (!isSelected) {
                    lbl.setBackground(row % 2 == 0 ? Color.WHITE : ThemeManager.TABLE_ROW_ALT);
                    lbl.setForeground(ThemeManager.TEXT_PRIMARY);
                } else {
                    lbl.setBackground(ThemeManager.TABLE_SELECTION_BG);
                    lbl.setForeground(ThemeManager.TABLE_SELECTION_FG);
                }
                if (value instanceof Number) {
                    lbl.setHorizontalAlignment(SwingConstants.CENTER);
                } else if (value instanceof String s && (s.endsWith("đ") || s.endsWith("%"))) {
                    lbl.setHorizontalAlignment(SwingConstants.RIGHT);
                } else {
                    lbl.setHorizontalAlignment(SwingConstants.LEFT);
                }
                return lbl;
            }
        };
        table.setDefaultRenderer(Object.class, cellRenderer);
        table.setDefaultRenderer(Number.class, cellRenderer);
        table.setDefaultRenderer(Integer.class, cellRenderer);
        table.setDefaultRenderer(Icon.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable tbl, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                JLabel lbl = (JLabel) super.getTableCellRendererComponent(tbl, "", isSelected, false, row, column);
                lbl.setHorizontalAlignment(SwingConstants.CENTER);
                lbl.setVerticalAlignment(SwingConstants.CENTER);
                lbl.setIcon(value instanceof Icon ic ? ic : null);
                lbl.setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 6));
                lbl.setBackground(isSelected ? ThemeManager.TABLE_SELECTION_BG
                        : (row % 2 == 0 ? Color.WHITE : ThemeManager.TABLE_ROW_ALT));
                return lbl;
            }
        });
    }

    /**
     * Registers a clean double-click handler on a table row (triggers only when a valid row is selected).
     */
    public static void onDoubleClick(JTable table, Runnable action) {
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && table.getSelectedRow() >= 0) {
                    action.run();
                }
            }
        });
    }

    // -------------------------------------------------------------------------
    // Dashboard KPI Card
    // -------------------------------------------------------------------------

    public static JPanel createKpiCard(String title, JLabel valueLabel, JLabel subtitleLabel,
                                       Color accent, String svgName) {
        JPanel card = createCard(new MigLayout("insets 16 18 16 18, fill", "[][grow, fill]", "[]4[]4[]"));

        JLabel iconLbl = new JLabel(svgIcon(svgName, 46));
        card.add(iconLbl, "spany 3, aligny center, gapright 12");

        JLabel titleLbl = new JLabel(title);
        titleLbl.setFont(new Font("Segoe UI", Font.BOLD, 11));
        titleLbl.setForeground(ThemeManager.TEXT_MUTED);
        card.add(titleLbl, "wrap");

        valueLabel.setFont(new Font("Segoe UI", Font.BOLD, 21));
        valueLabel.setForeground(accent);
        card.add(valueLabel, "wrap");

        subtitleLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        subtitleLabel.setForeground(ThemeManager.TEXT_SECONDARY);
        card.add(subtitleLabel);

        return card;
    }

    /**
     * Convenience helper to make any content panel sit on the soft cool-gray canvas.
     */
    public static void applyCanvasBackground(JComponent panel) {
        panel.setBackground(ThemeManager.CANVAS_BG);
        panel.setOpaque(true);
    }

    // -------------------------------------------------------------------------
    // File Chooser & Money Parsing
    // -------------------------------------------------------------------------

    public static Path chooseSaveFile(Component parent, String defaultFileName, String extDesc, String ext) {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Chọn nơi lưu tệp");
        chooser.setSelectedFile(new File(defaultFileName));
        chooser.setFileFilter(new FileNameExtensionFilter(extDesc, ext));
        if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) {
            return null;
        }
        String path = chooser.getSelectedFile().getAbsolutePath();
        if (!path.toLowerCase().endsWith("." + ext.toLowerCase())) {
            path += "." + ext;
        }
        return Path.of(path);
    }

    public static Path chooseOpenExcelFile(Component parent) {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Chọn file Excel (.xlsx) để nhập");
        chooser.setFileFilter(new FileNameExtensionFilter("Excel Workbook (*.xlsx)", "xlsx"));
        if (chooser.showOpenDialog(parent) != JFileChooser.APPROVE_OPTION) {
            return null;
        }
        return chooser.getSelectedFile().toPath();
    }

    public static void openFileInDesktop(Component parent, Path path) {
        try {
            if (Desktop.isDesktopSupported() && path.toFile().exists()) {
                Desktop.getDesktop().open(path.toFile());
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(
                    parent,
                    "Đã lưu file thành công tại:\n" + path.toAbsolutePath(),
                    "Thành công",
                    JOptionPane.INFORMATION_MESSAGE
            );
        }
    }

    public static BigDecimal parseMoneyField(String raw, String fieldLabel) {
        if (raw == null || raw.isBlank()) {
            throw new com.loopy.shoestore.common.ValidationException(fieldLabel + " không được để trống.");
        }
        String cleaned = raw.trim().replace(".", "").replace(",", "").replace("đ", "").replace(" ", "");
        try {
            return new BigDecimal(cleaned);
        } catch (NumberFormatException e) {
            throw new com.loopy.shoestore.common.ValidationException(fieldLabel + " phải là số tiền hợp lệ.");
        }
    }
}
