package com.loopy.shoestore.ui.common;

import com.loopy.shoestore.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.KeyEvent;

/**
 * Clean corporate modal dialog with a solid Sky-Blue header banner, screen-aware auto-sizing,
 * zero-clipping width tracking, and centered Sky-Blue Confirm + Coral-Red Cancel buttons.
 */
public final class StyledDialog {

    private StyledDialog() {
    }

    /**
     * Displays a modal form dialog and returns {@code true} if the user clicked the primary confirm button.
     */
    public static boolean showConfirmForm(Component parent, String title, JPanel formBody,
                                          String confirmText, String cancelText, int minWidth) {
        Window owner = parent instanceof Window w ? w : SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, title, JDialog.ModalityType.APPLICATION_MODAL);
        dialog.setLayout(new BorderLayout());
        dialog.getContentPane().setBackground(Color.WHITE);

        // Top Sky-Blue Banner
        dialog.add(createBanner(title), BorderLayout.NORTH);

        // Width-tracking white body inside a borderless vertical scroll pane (zero horizontal clipping)
        WidthTrackingPanel bodyWrapper = new WidthTrackingPanel(new BorderLayout());
        bodyWrapper.setBackground(Color.WHITE);
        bodyWrapper.setBorder(BorderFactory.createEmptyBorder(20, 26, 14, 26));
        formBody.setOpaque(false);
        bodyWrapper.add(formBody, BorderLayout.CENTER);

        JScrollPane bodyScroll = new JScrollPane(bodyWrapper);
        bodyScroll.setBorder(BorderFactory.createEmptyBorder());
        bodyScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        bodyScroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        bodyScroll.getVerticalScrollBar().setUnitIncrement(16);
        bodyScroll.getViewport().setBackground(Color.WHITE);
        dialog.add(bodyScroll, BorderLayout.CENTER);

        // Footer with centered Confirm + Cancel
        final boolean[] confirmed = {false};
        JPanel footer = new JPanel(new MigLayout("insets 8 26 20 26, align center", "[][]", "[]"));
        footer.setBackground(Color.WHITE);

        JButton btnConfirm = UiUtils.primaryButton(confirmText != null ? confirmText : "Lưu thông tin");
        btnConfirm.setPreferredSize(new Dimension(160, 40));
        btnConfirm.addActionListener(e -> {
            confirmed[0] = true;
            dialog.dispose();
        });

        JButton btnCancel = UiUtils.dangerButton(cancelText != null ? cancelText : "Huỷ bỏ");
        btnCancel.setPreferredSize(new Dimension(136, 40));
        btnCancel.addActionListener(e -> dialog.dispose());

        footer.add(btnConfirm, "h 40!, w 160::");
        footer.add(btnCancel, "h 40!, w 136::, gapleft 12");
        dialog.add(footer, BorderLayout.SOUTH);

        dialog.getRootPane().setDefaultButton(btnConfirm);
        bindEscapeToClose(dialog);

        dialog.pack();
        Dimension pref = dialog.getPreferredSize();
        configureModalSize(dialog, owner, Math.max(pref.width + 12, minWidth), Math.max(pref.height + 16, 260));
        dialog.setVisible(true);
        return confirmed[0];
    }

    /**
     * Displays a clean modal viewer dialog (e.g. Stock Card, Purchase History, Audit JSON) with a Sky-Blue header.
     */
    public static void showViewer(Component parent, String title, JComponent content, int width, int height) {
        Window owner = parent instanceof Window w ? w : SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, title, JDialog.ModalityType.APPLICATION_MODAL);
        dialog.setLayout(new BorderLayout());
        dialog.getContentPane().setBackground(Color.WHITE);

        dialog.add(createBanner(title), BorderLayout.NORTH);

        JPanel body = new JPanel(new BorderLayout());
        body.setBackground(Color.WHITE);
        body.setBorder(BorderFactory.createEmptyBorder(16, 20, 10, 20));
        if (content instanceof JScrollPane) {
            body.add(content, BorderLayout.CENTER);
        } else {
            WidthTrackingPanel wrap = new WidthTrackingPanel(new BorderLayout());
            wrap.setBackground(Color.WHITE);
            wrap.add(content, BorderLayout.CENTER);
            JScrollPane sp = new JScrollPane(wrap);
            sp.setBorder(BorderFactory.createEmptyBorder());
            sp.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            sp.getVerticalScrollBar().setUnitIncrement(16);
            sp.getViewport().setBackground(Color.WHITE);
            body.add(sp, BorderLayout.CENTER);
        }
        dialog.add(body, BorderLayout.CENTER);

        JPanel footer = new JPanel(new MigLayout("insets 8 20 18 20, align center"));
        footer.setBackground(Color.WHITE);
        JButton btnClose = UiUtils.primaryButton("Đóng");
        btnClose.addActionListener(e -> dialog.dispose());
        footer.add(btnClose, "h 38!, w 124!");
        dialog.add(footer, BorderLayout.SOUTH);

        dialog.getRootPane().setDefaultButton(btnClose);
        bindEscapeToClose(dialog);

        dialog.pack();
        Dimension pref = dialog.getPreferredSize();
        configureModalSize(dialog, owner, Math.max(width, Math.min(pref.width + 16, width + 140)), Math.max(height, pref.height + 12));
        dialog.setVisible(true);
    }

    /**
     * Sizes and centers a modal JDialog cleanly within the usable desktop bounds (never clipped behind taskbar or screen edges).
     */
    public static void configureModalSize(JDialog dialog, Component owner, int desiredWidth, int desiredHeight) {
        Rectangle usable = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        int maxW = Math.max(480, usable.width - 40);
        int maxH = Math.max(360, usable.height - 40);
        int finalW = Math.min(Math.max(desiredWidth, 420), maxW);
        int finalH = Math.min(Math.max(desiredHeight, 260), maxH);
        dialog.setSize(finalW, finalH);
        dialog.setMinimumSize(new Dimension(Math.min(finalW, 440), Math.min(finalH, 260)));
        dialog.setLocationRelativeTo(owner);
    }

    public static void bindEscapeToClose(JDialog dialog) {
        dialog.getRootPane().registerKeyboardAction(
                e -> dialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );
    }

    /**
     * Creates a reusable Sky-Blue top banner panel for custom modal dialogs.
     */
    public static JPanel createBanner(String title) {
        JPanel banner = new JPanel(new BorderLayout());
        banner.setBackground(ThemeManager.BRAND_PRIMARY);
        banner.setPreferredSize(new Dimension(100, 56));
        banner.setBorder(BorderFactory.createEmptyBorder(0, 20, 0, 20));

        JLabel lbl = new JLabel(title.toUpperCase(), SwingConstants.CENTER);
        lbl.setFont(new Font("Segoe UI", Font.BOLD, 17));
        lbl.setForeground(Color.WHITE);
        banner.add(lbl, BorderLayout.CENTER);
        return banner;
    }

    /**
     * Builds a clean vertical field block (Label directly above an input control) with wmin 0
     * so long combo items or initial text values never push dialog columns off-screen.
     */
    public static JPanel fieldGroup(String labelText, JComponent input) {
        if (input instanceof JComboBox<?> combo) {
            combo.setMinimumSize(new Dimension(0, 36));
        }
        JPanel p = new JPanel(new MigLayout("insets 0, gap 0, wrap 1, fillx", "[grow, fill]", "[]6[]"));
        p.setOpaque(false);
        p.setMinimumSize(new Dimension(0, 0));
        JLabel lbl = new JLabel(labelText);
        lbl.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lbl.setForeground(ThemeManager.TEXT_SECONDARY);
        p.add(lbl, "growx, wmin 0");
        p.add(input, "growx, wmin 0, h 36::");
        return p;
    }

    private static final class WidthTrackingPanel extends JPanel implements Scrollable {
        WidthTrackingPanel(BorderLayout layout) {
            super(layout);
        }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) { return 16; }
        @Override public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) { return 64; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }
}
