package com.loopy.shoestore.ui.pos;

import com.loopy.shoestore.report.VietQrGenerator;
import com.loopy.shoestore.ui.common.StyledDialog;
import com.loopy.shoestore.ui.common.UiUtils;
import com.loopy.shoestore.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.math.BigDecimal;

/**
 * Clean corporate VietQR modal dialog with Sky-Blue banner and offline EMVCo QR image.
 */
public class VietQrDialog extends JDialog {

    private boolean confirmed = false;

    public VietQrDialog(Window owner, VietQrGenerator generator, BigDecimal amount, String reference) {
        super(owner, "Thanh toán chuyển khoản — VietQR", ModalityType.APPLICATION_MODAL);
        initUi(generator, amount, reference);
        StyledDialog.bindEscapeToClose(this);
        pack();
        StyledDialog.configureModalSize(this, owner, Math.max(getPreferredSize().width + 16, 470), Math.max(getPreferredSize().height + 16, 560));
    }

    private void initUi(VietQrGenerator generator, BigDecimal amount, String reference) {
        setLayout(new BorderLayout());
        getContentPane().setBackground(Color.WHITE);

        add(StyledDialog.createBanner("Quét mã VietQR để thanh toán"), BorderLayout.NORTH);

        JPanel body = new JPanel(new MigLayout("insets 20 26 14 26, wrap 1, align center", "[grow, center]", "[]12[]14[]4[]4[]"));
        body.setBackground(Color.WHITE);

        JLabel amtLabel = new JLabel(UiUtils.formatVnd(amount));
        amtLabel.setFont(new Font("Segoe UI", Font.BOLD, 26));
        amtLabel.setForeground(ThemeManager.BRAND_PRIMARY);
        body.add(amtLabel);

        BufferedImage qrImage = generator.generateQrImage(amount, reference, 240);
        JLabel qrLabel = new JLabel(new ImageIcon(qrImage));
        qrLabel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeManager.BORDER_LIGHT, 1, true),
                BorderFactory.createEmptyBorder(8, 8, 8, 8)
        ));
        qrLabel.setOpaque(true);
        qrLabel.setBackground(Color.WHITE);
        body.add(qrLabel);

        JLabel lblOwner = new JLabel("Chủ tài khoản: " + generator.getAccountName(), SwingConstants.CENTER);
        lblOwner.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        lblOwner.setForeground(ThemeManager.TEXT_PRIMARY);
        body.add(lblOwner);

        JLabel lblAcc = new JLabel("Số tài khoản: " + generator.getAccountNo() + "  (BIN: " + generator.getBankBin() + ")", SwingConstants.CENTER);
        lblAcc.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        lblAcc.setForeground(ThemeManager.TEXT_SECONDARY);
        body.add(lblAcc);

        JLabel refLbl = new JLabel("Nội dung chuyển khoản: " + reference, SwingConstants.CENTER);
        refLbl.setFont(new Font("Segoe UI", Font.BOLD, 13));
        refLbl.setForeground(ThemeManager.BRAND_TEXT_NAVY);
        body.add(refLbl);

        add(body, BorderLayout.CENTER);

        JPanel footer = new JPanel(new MigLayout("insets 8 26 20 26, gap 12, fillx", "[grow][grow]"));
        footer.setBackground(Color.WHITE);
        JButton btnConfirm = UiUtils.primaryButton("Xác nhận đã nhận tiền");
        btnConfirm.addActionListener(e -> {
            confirmed = true;
            dispose();
        });
        JButton btnCancel = UiUtils.dangerButton("Huỷ bỏ");
        btnCancel.addActionListener(e -> dispose());

        footer.add(btnConfirm, "growx, h 40!");
        footer.add(btnCancel, "growx, h 40!");
        add(footer, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(btnConfirm);
    }

    public boolean isConfirmed() {
        return confirmed;
    }
}
