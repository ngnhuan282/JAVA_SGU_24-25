package com.loopy.shoestore.ui.common;

import com.formdev.flatlaf.FlatClientProperties;
import com.loopy.shoestore.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.util.List;

/**
 * Reusable modern table pagination footer bar:
 * - Displays live record range ("Hiển thị 1 – 15 / 73 bản ghi")
 * - Page size selector (10 / 15 / 20 / 50 rows per page)
 * - First / Previous / Page X of Y / Next / Last controls
 * - Supports both server-side SQL pagination and in-memory list slicing
 */
public class PaginationBar extends JPanel {

    private static final Integer[] PAGE_SIZE_OPTIONS = {10, 15, 20, 50};

    private final JLabel lblInfo = new JLabel("Hiển thị 0 bản ghi");
    private final JComboBox<Integer> cboPageSize = UiUtils.styleFilterCombo(new JComboBox<>(PAGE_SIZE_OPTIONS));
    private final JButton btnFirst = navButton("«", "Trang đầu");
    private final JButton btnPrev = navButton("‹ Trước", "Trang trước");
    private final JLabel lblPage = new JLabel("Trang 1 / 1", SwingConstants.CENTER);
    private final JButton btnNext = navButton("Sau ›", "Trang kế tiếp");
    private final JButton btnLast = navButton("»", "Trang cuối");

    private final Runnable onPageChange;

    private int currentPage = 0; // 0-indexed
    private int pageSize;
    private long totalElements = 0;
    private int totalPages = 1;
    private boolean suppressEvents = false;

    private final boolean compact;

    public PaginationBar(Runnable onPageChange) {
        this(15, onPageChange, false);
    }

    public PaginationBar(int defaultPageSize, Runnable onPageChange) {
        this(defaultPageSize, onPageChange, false);
    }

    public PaginationBar(int defaultPageSize, Runnable onPageChange, boolean compact) {
        this.pageSize = defaultPageSize;
        this.onPageChange = onPageChange;
        this.compact = compact;

        setOpaque(false);
        setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeManager.BORDER_LIGHT));

        lblInfo.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblInfo.setForeground(ThemeManager.TEXT_SECONDARY);

        cboPageSize.setSelectedItem(defaultPageSize);
        cboPageSize.addActionListener(e -> {
            if (suppressEvents) return;
            Integer selected = (Integer) cboPageSize.getSelectedItem();
            if (selected != null && selected != pageSize) {
                pageSize = selected;
                currentPage = 0;
                fireChange();
            }
        });

        lblPage.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblPage.setForeground(ThemeManager.BRAND_TEXT_NAVY);
        lblPage.setOpaque(true);
        lblPage.setBackground(ThemeManager.CANVAS_BG);
        lblPage.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeManager.BORDER_LIGHT, 1, true),
                BorderFactory.createEmptyBorder(4, compact ? 8 : 12, 4, compact ? 8 : 12)
        ));

        btnFirst.addActionListener(e -> goToPage(0));
        btnPrev.addActionListener(e -> goToPage(currentPage - 1));
        btnNext.addActionListener(e -> goToPage(currentPage + 1));
        btnLast.addActionListener(e -> goToPage(totalPages - 1));

        if (compact) {
            btnPrev.setText("‹");
            btnNext.setText("›");
            setLayout(new MigLayout("insets 8 12 8 12, gap 4, fillx", "[grow, fill][][][][][][]", "[]"));
            add(lblInfo, "growx, wmin 0");
            add(cboPageSize, "w 58!, h 28!");
            add(btnFirst, "w 28!, h 28!");
            add(btnPrev, "w 28!, h 28!");
            add(lblPage, "w 52::, h 28!");
            add(btnNext, "w 28!, h 28!");
            add(btnLast, "w 28!, h 28!");
        } else {
            JLabel lblSizeCap = new JLabel("Số dòng/trang:");
            lblSizeCap.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            lblSizeCap.setForeground(ThemeManager.TEXT_MUTED);
            setLayout(new MigLayout("insets 8 16 8 16, gap 8, fillx", "[grow][][][][][][][]", "[]"));
            add(lblInfo, "growx, wmin 0");
            add(lblSizeCap);
            add(cboPageSize, "w 68!, h 30!");
            add(btnFirst, "w 34!, h 30!");
            add(btnPrev, "h 30!");
            add(lblPage, "w 96::, h 30!");
            add(btnNext, "h 30!");
            add(btnLast, "w 34!, h 30!");
        }

        updateControls();
    }

    public int getCurrentPage() {
        return currentPage;
    }

    public int getPageSize() {
        return pageSize;
    }

    public long getTotalElements() {
        return totalElements;
    }

    public int getTotalPages() {
        return totalPages;
    }

    /**
     * Resets back to the first page without firing a change callback (call before reload on filter change).
     */
    public void resetToFirstPage() {
        this.currentPage = 0;
    }

    /**
     * Updates the bar state from server-side pagination metadata.
     */
    public void update(int pageZeroBased, long totalElements) {
        this.totalElements = Math.max(0, totalElements);
        this.totalPages = Math.max(1, (int) Math.ceil((double) this.totalElements / pageSize));
        this.currentPage = Math.max(0, Math.min(pageZeroBased, this.totalPages - 1));
        updateControls();
    }

    /**
     * Slices an already-filtered full list for the active page and updates the pagination display cleanly.
     */
    public <T> List<T> sliceList(List<T> fullList) {
        if (fullList == null || fullList.isEmpty()) {
            update(0, 0);
            return List.of();
        }
        update(currentPage, fullList.size());
        int from = currentPage * pageSize;
        int to = Math.min(from + pageSize, fullList.size());
        return fullList.subList(from, to);
    }

    public void goToPage(int targetPage) {
        int clamped = Math.max(0, Math.min(targetPage, totalPages - 1));
        if (clamped != currentPage) {
            currentPage = clamped;
            updateControls();
            fireChange();
        }
    }

    private void fireChange() {
        if (onPageChange != null) {
            onPageChange.run();
        }
    }

    private void updateControls() {
        if (totalElements == 0) {
            lblInfo.setText(compact ? "0 bản ghi" : "Không có bản ghi nào");
        } else {
            long start = (long) currentPage * pageSize + 1;
            long end = Math.min(totalElements, (long) (currentPage + 1) * pageSize);
            lblInfo.setText(compact
                    ? String.format("%d – %d / %d", start, end, totalElements)
                    : String.format("Hiển thị %d – %d / %d bản ghi", start, end, totalElements));
        }
        lblPage.setText(compact
                ? String.format("%d / %d", currentPage + 1, totalPages)
                : String.format("Trang %d / %d", currentPage + 1, totalPages));

        boolean hasPrev = currentPage > 0;
        boolean hasNext = currentPage < totalPages - 1;
        btnFirst.setEnabled(hasPrev);
        btnPrev.setEnabled(hasPrev);
        btnNext.setEnabled(hasNext);
        btnLast.setEnabled(hasNext);
    }

    private static JButton navButton(String text, String tooltip) {
        JButton btn = new JButton(text);
        btn.setToolTipText(tooltip);
        btn.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btn.setForeground(ThemeManager.TEXT_PRIMARY);
        btn.setBackground(Color.WHITE);
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.putClientProperty(FlatClientProperties.STYLE,
                "arc: 8; background: #FFFFFF; hoverBackground: #ECF6FF; pressedBackground: #D6EDFF; "
                        + "borderColor: #CBD5E1; borderWidth: 1; margin: 2,8,2,8");
        return btn;
    }
}
