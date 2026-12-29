package com.loopy.shoestore.ui.common;

import com.loopy.shoestore.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Window;
import java.awt.event.KeyEvent;

/**
 * Clean corporate modal dialog with a solid Sky-Blue header banner, spacious white body,
 * and centered Sky-Blue Confirm + Coral-Red Cancel buttons.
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
        JPanel banner = createBanner(title);
        dialog.add(banner, BorderLayout.NORTH);

        // Spacious White Form Body
        JPanel bodyWrapper = new JPanel(new BorderLayout());
        bodyWrapper.setBackground(Color.WHITE);
        bodyWrapper.setBorder(BorderFactory.createEmptyBorder(20, 28, 14, 28));
        formBody.setOpaque(false);
        bodyWrapper.add(formBody, BorderLayout.CENTER);
        dialog.add(bodyWrapper, BorderLayout.CENTER);

        // Footer with centered Confirm + Cancel
        final boolean[] confirmed = {false};
        JPanel footer = new JPanel(new MigLayout("insets 8 28 22 28, align center", "[][]", "[]"));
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
        dialog.getRootPane().registerKeyboardAction(
                e -> dialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );

        dialog.pack();
        int finalWidth = Math.max(dialog.getWidth(), minWidth);
        int finalHeight = Math.min(Math.max(dialog.getHeight(), 260), 720);
        dialog.setSize(finalWidth, finalHeight);
        dialog.setMinimumSize(new Dimension(Math.min(minWidth, 440), 240));
        dialog.setLocationRelativeTo(owner);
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
        body.add(content, BorderLayout.CENTER);
        dialog.add(body, BorderLayout.CENTER);

        JPanel footer = new JPanel(new MigLayout("insets 8 20 18 20, align center"));
        footer.setBackground(Color.WHITE);
        JButton btnClose = UiUtils.primaryButton("Đóng");
        btnClose.addActionListener(e -> dialog.dispose());
        footer.add(btnClose, "h 38!, w 124!");
        dialog.add(footer, BorderLayout.SOUTH);

        dialog.getRootPane().setDefaultButton(btnClose);
        dialog.getRootPane().registerKeyboardAction(
                e -> dialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );

        dialog.setSize(width, height);
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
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
     * Builds a clean vertical field block (Label directly above an input control, matching the modern dialog layout).
     */
    public static JPanel fieldGroup(String labelText, JComponent input) {
        JPanel p = new JPanel(new MigLayout("insets 0, gap 0, wrap 1, fillx", "[grow, fill]", "[]6[]"));
        p.setOpaque(false);
        JLabel lbl = new JLabel(labelText);
        lbl.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lbl.setForeground(ThemeManager.TEXT_SECONDARY);
        p.add(lbl);
        p.add(input, "growx, h 36::");
        return p;
    }
}
