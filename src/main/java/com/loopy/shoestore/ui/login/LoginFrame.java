package com.loopy.shoestore.ui.login;

import com.formdev.flatlaf.FlatClientProperties;
import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.ui.common.AsyncTask;
import com.loopy.shoestore.ui.common.UiUtils;
import com.loopy.shoestore.ui.main.MainFrame;
import com.loopy.shoestore.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;

/**
 * Clean White & Sky-Blue desktop login window with vector SVG branding and BCrypt authentication.
 */
public class LoginFrame extends JFrame {

    private final AppContext context;
    private final JTextField txtUsername = new JTextField();
    private final JPasswordField txtPassword = new JPasswordField();
    private final JButton btnLogin = UiUtils.primaryButton("Đăng nhập hệ thống");

    public LoginFrame(AppContext context) {
        this.context = context;
        setTitle("Đăng nhập — " + context.getConfig().getAppName());
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(940, 540);
        setMinimumSize(new Dimension(860, 500));
        setLocationRelativeTo(null);
        initUi();
    }

    private void initUi() {
        JPanel root = new JPanel(new MigLayout("insets 0, gap 0, fill", "[44%][56%]", "[grow]"));
        root.setBackground(Color.WHITE);

        // Left clean soft-blue showcase panel
        JPanel brandPanel = new JPanel(new MigLayout(
                "insets 32 24 24 24, wrap 1, align center center", "[grow, center]", "push[]14[]6[]20[]push[]"));
        brandPanel.setBackground(ThemeManager.CANVAS_BG);
        brandPanel.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, ThemeManager.BORDER_LIGHT));

        JLabel logoLbl = new JLabel(UiUtils.svgIcon("brand-shoe", 88));
        brandPanel.add(logoLbl);

        JLabel lblShop = new JLabel("LOOPY SHOE STORE");
        lblShop.setFont(new Font("Segoe UI", Font.BOLD, 24));
        lblShop.setForeground(ThemeManager.BRAND_TEXT_NAVY);
        brandPanel.add(lblShop);

        JLabel lblSub = new JLabel(
                "<html><div style='text-align:center'>Hệ thống quản lý bán giày POS<br>&amp; Kho hàng nội bộ</div></html>",
                SwingConstants.CENTER
        );
        lblSub.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
        lblSub.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        lblSub.setForeground(ThemeManager.TEXT_SECONDARY);
        brandPanel.add(lblSub);

        JPanel featuresCard = UiUtils.createCard(new MigLayout("insets 14 16 14 16, wrap 1, gap 9", "[left]"));
        featuresCard.add(featureBadge("Bán hàng POS nhanh • VietQR • In tem mã vạch", "act-check"));
        featuresCard.add(featureBadge("Quản lý biến thể Size × Màu & Thẻ kho ACID", "nav-catalog"));
        featuresCard.add(featureBadge("Báo cáo doanh thu, Ca thu ngân & Phân quyền", "nav-audit"));
        brandPanel.add(featuresCard, "growx");

        JLabel lblVersion = new JLabel("v" + context.getConfig().getAppVersion() + "  •  Database Schema v" + context.getSchemaVersion());
        lblVersion.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblVersion.setForeground(ThemeManager.TEXT_MUTED);
        brandPanel.add(lblVersion);

        // Right crisp white login form
        JPanel formPanel = new JPanel(new MigLayout(
                "insets 44 48 32 48, wrap 1, fillx", "[grow, fill]", "push[]4[]24[]6[]14[]6[]22[]18[]push"));
        formPanel.setBackground(Color.WHITE);

        JLabel lblTitle = new JLabel("Đăng nhập");
        lblTitle.setFont(new Font("Segoe UI", Font.BOLD, 28));
        lblTitle.setForeground(ThemeManager.BRAND_PRIMARY);
        formPanel.add(lblTitle);

        JLabel lblHint = new JLabel("Sử dụng tài khoản nhân viên được cấp để truy cập hệ thống");
        lblHint.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        lblHint.setForeground(ThemeManager.TEXT_MUTED);
        formPanel.add(lblHint);

        JLabel lblUser = new JLabel("Tên đăng nhập");
        lblUser.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lblUser.setForeground(ThemeManager.TEXT_PRIMARY);
        formPanel.add(lblUser);

        txtUsername.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Nhập tên đăng nhập (VD: admin, sales, warehouse)");
        txtUsername.putClientProperty(FlatClientProperties.TEXT_FIELD_SHOW_CLEAR_BUTTON, true);
        txtUsername.putClientProperty(FlatClientProperties.STYLE, "arc: 10; margin: 0,10,0,10");
        formPanel.add(txtUsername, "h 40!");

        JLabel lblPass = new JLabel("Mật khẩu");
        lblPass.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lblPass.setForeground(ThemeManager.TEXT_PRIMARY);
        formPanel.add(lblPass);

        txtPassword.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Nhập mật khẩu");
        txtPassword.putClientProperty(FlatClientProperties.STYLE, "arc: 10; margin: 0,10,0,10; showRevealButton: true");
        formPanel.add(txtPassword, "h 40!");

        btnLogin.setFont(new Font("Segoe UI", Font.BOLD, 14));
        btnLogin.addActionListener(e -> doLogin());
        formPanel.add(btnLogin, "h 44!");

        JPanel demoBox = new JPanel(new MigLayout("insets 10 14 10 14, fillx", "[grow, fill]"));
        demoBox.setBackground(ThemeManager.CANVAS_BG);
        demoBox.setBorder(BorderFactory.createLineBorder(ThemeManager.BORDER_LIGHT, 1, true));
        JLabel lblDemo = new JLabel(
                "<html><span style='color:#475569'>Tài khoản demo:</span><br>"
                        + "<b>admin</b> / admin123 &nbsp;•&nbsp; <b>sales</b> / sales123 &nbsp;•&nbsp; <b>warehouse</b> / warehouse123</html>"
        );
        lblDemo.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        demoBox.add(lblDemo, "growx, wmin 0");
        formPanel.add(demoBox, "growx");

        getRootPane().setDefaultButton(btnLogin);

        root.add(brandPanel, "grow");
        root.add(formPanel, "grow");
        setContentPane(root);
    }

    private static JLabel featureBadge(String text, String svgName) {
        JLabel lbl = new JLabel(text, UiUtils.svgIcon(svgName, 16), SwingConstants.LEFT);
        lbl.setIconTextGap(9);
        lbl.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lbl.setForeground(ThemeManager.TEXT_SECONDARY);
        lbl.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 10));
        return lbl;
    }

    private void doLogin() {
        String username = txtUsername.getText();
        String password = new String(txtPassword.getPassword());
        btnLogin.setEnabled(false);

        AsyncTask.run(
                this,
                () -> context.getAuthService().login(username, password),
                user -> {
                    MainFrame mainFrame = new MainFrame(context);
                    mainFrame.setVisible(true);
                    dispose();
                },
                () -> btnLogin.setEnabled(true)
        );
    }
}
