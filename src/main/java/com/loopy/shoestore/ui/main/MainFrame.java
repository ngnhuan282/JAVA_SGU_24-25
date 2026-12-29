package com.loopy.shoestore.ui.main;

import com.formdev.flatlaf.FlatClientProperties;
import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.domain.AuthenticatedUser;
import com.loopy.shoestore.domain.Role;
import com.loopy.shoestore.event.AppEvents;
import com.loopy.shoestore.ui.audit.AuditLogPanel;
import com.loopy.shoestore.ui.catalog.CatalogPanel;
import com.loopy.shoestore.ui.common.AsyncTask;
import com.loopy.shoestore.ui.common.StyledDialog;
import com.loopy.shoestore.ui.common.UiUtils;
import com.loopy.shoestore.ui.customer.CustomerPanel;
import com.loopy.shoestore.ui.dashboard.DashboardPanel;
import com.loopy.shoestore.ui.inventory.PurchaseOrderPanel;
import com.loopy.shoestore.ui.inventory.SupplierPanel;
import com.loopy.shoestore.ui.login.LoginFrame;
import com.loopy.shoestore.ui.order.OrderHistoryPanel;
import com.loopy.shoestore.ui.pos.PosPanel;
import com.loopy.shoestore.ui.promotion.PromotionPanel;
import com.loopy.shoestore.ui.shift.ShiftPanel;
import com.loopy.shoestore.ui.staff.StaffPanel;
import com.loopy.shoestore.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JSeparator;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Clean White Sidebar + Soft Ice-Gray Canvas application shell modeled on modern desktop inventory suites:
 * - Pure white left sidebar with crisp SVG vector icons and soft sky-blue (#C3E5FF) active pill
 * - Role-based navigation (ADMIN / SALES_STAFF / WAREHOUSE_STAFF)
 * - Live Cash Shift status indicator & AppEventBus synchronization
 */
public class MainFrame extends JFrame {

    private static final String NAV_IDLE_STYLE =
            "arc: 10; background: #FFFFFF; hoverBackground: #ECF6FF; pressedBackground: #D6EDFF; "
                    + "borderWidth: 0; focusWidth: 0; margin: 0,12,0,12";
    private static final String NAV_ACTIVE_STYLE =
            "arc: 10; background: #C3E5FF; hoverBackground: #B3DDFD; pressedBackground: #9ED3FC; "
                    + "borderWidth: 0; focusWidth: 0; margin: 0,12,0,12";

    private final AppContext context;
    private final AuthenticatedUser currentUser;

    private final CardLayout cardLayout = new CardLayout();
    private final JPanel contentCards = new JPanel(cardLayout);
    private final Map<String, JButton> navButtons = new LinkedHashMap<>();
    private final Map<String, Runnable> refreshers = new LinkedHashMap<>();
    private final JLabel lblShiftBadge = new JLabel("Đang kiểm tra ca...");

    private String activeCard = "DASHBOARD";

    public MainFrame(AppContext context) {
        this.context = context;
        this.currentUser = context.getSessionContext().requireAuthenticated();

        setTitle("Hệ thống quản lý cửa hàng giày — " + context.getConfig().getAppName());
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1400, 860);
        setMinimumSize(new Dimension(1180, 700));
        setLocationRelativeTo(null);

        initUi();
        subscribeEvents();
        updateShiftBadge();
        switchCard(defaultCardForRole(currentUser.role()));
    }

    private void initUi() {
        setLayout(new BorderLayout());
        getContentPane().setBackground(ThemeManager.CANVAS_BG);

        // --- Pure White Left Sidebar ---
        JPanel sidebar = new JPanel(new MigLayout("insets 0, gap 0, wrap 1, fillx", "[244!, fill]", "[][][grow][]"));
        sidebar.setBackground(ThemeManager.SURFACE_BG);
        sidebar.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, ThemeManager.BORDER_LIGHT));

        // User Profile Header (Avatar on left, Name + Role + Shift pill on right)
        JPanel profileHeader = new JPanel(new MigLayout("insets 16 14 14 14, gap 10 2, fillx", "[][grow]", "[]2[]4[]"));
        profileHeader.setBackground(ThemeManager.SURFACE_BG);

        JLabel lblAvatar = new JLabel(UiUtils.svgIcon("avatar-user", 46));
        JLabel lblName = new JLabel(currentUser.fullName());
        lblName.setFont(new Font("Segoe UI", Font.BOLD, 14));
        lblName.setForeground(ThemeManager.TEXT_PRIMARY);

        JLabel lblRole = new JLabel(currentUser.role().getDisplayName());
        lblRole.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblRole.setForeground(ThemeManager.TEXT_MUTED);

        lblShiftBadge.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblShiftBadge.setForeground(ThemeManager.WARNING_AMBER);

        profileHeader.add(lblAvatar, "spany 3, aligny center");
        profileHeader.add(lblName, "growx, wrap");
        profileHeader.add(lblRole, "growx, wrap");
        profileHeader.add(lblShiftBadge, "growx");

        sidebar.add(profileHeader, "growx");

        JSeparator topDiv = new JSeparator();
        topDiv.setForeground(ThemeManager.BORDER_LIGHT);
        sidebar.add(topDiv, "growx");

        // Navigation Items
        JPanel navList = new JPanel(new MigLayout("insets 10 10 10 10, gap 4, wrap 1, fillx", "[grow, fill]"));
        navList.setBackground(ThemeManager.SURFACE_BG);

        Role role = currentUser.role();

        DashboardPanel dashboardPanel = new DashboardPanel(context);
        registerPanel(navList, "DASHBOARD", "Trang chủ", "nav-dashboard", dashboardPanel, dashboardPanel::refreshData);

        if (role == Role.ADMIN || role == Role.SALES_STAFF) {
            PosPanel posPanel = new PosPanel(context);
            registerPanel(navList, "POS", "Bán hàng POS", "nav-pos", posPanel, posPanel::refreshData);

            ShiftPanel shiftPanel = new ShiftPanel(context);
            registerPanel(navList, "SHIFT", "Ca thu ngân", "nav-shift", shiftPanel, shiftPanel::refreshData);
        }

        CatalogPanel catalogPanel = new CatalogPanel(context);
        registerPanel(navList, "CATALOG", "Sản phẩm", "nav-catalog", catalogPanel, catalogPanel::refreshData);

        OrderHistoryPanel orderPanel = new OrderHistoryPanel(context);
        registerPanel(navList, "ORDERS", "Hóa đơn & Đổi size", "nav-orders", orderPanel, orderPanel::refreshData);

        if (role == Role.ADMIN || role == Role.WAREHOUSE_STAFF) {
            PurchaseOrderPanel poPanel = new PurchaseOrderPanel(context);
            registerPanel(navList, "PURCHASE", "Phiếu nhập", "nav-purchase", poPanel, poPanel::refreshData);

            SupplierPanel supplierPanel = new SupplierPanel(context);
            registerPanel(navList, "SUPPLIER", "Nhà cung cấp", "nav-supplier", supplierPanel, supplierPanel::refreshData);
        }

        PromotionPanel promoPanel = new PromotionPanel(context);
        registerPanel(navList, "PROMO", "Khuyến mãi", "nav-promo", promoPanel, promoPanel::refreshData);

        CustomerPanel customerPanel = new CustomerPanel(context);
        registerPanel(navList, "CUSTOMER", "Khách hàng", "nav-customer", customerPanel, customerPanel::refreshData);

        if (role == Role.ADMIN) {
            StaffPanel staffPanel = new StaffPanel(context);
            registerPanel(navList, "STAFF", "Nhân viên & Tài khoản", "nav-staff", staffPanel, staffPanel::refreshData);

            AuditLogPanel auditPanel = new AuditLogPanel(context);
            registerPanel(navList, "AUDIT", "Nhật ký kiểm toán", "nav-audit", auditPanel, auditPanel::refreshData);
        }

        sidebar.add(navList, "growx, aligny top");

        // Footer Controls (Change Password & Logout)
        JPanel footerPanel = new JPanel(new MigLayout("insets 8 10 14 10, gap 4, wrap 1, fillx", "[grow, fill]"));
        footerPanel.setBackground(ThemeManager.SURFACE_BG);
        footerPanel.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeManager.BORDER_LIGHT));

        JButton btnChangePw = sidebarFooterButton("Đổi mật khẩu", "nav-password", ThemeManager.TEXT_SECONDARY);
        btnChangePw.addActionListener(e -> openChangePasswordDialog());

        JButton btnLogout = sidebarFooterButton("Đăng xuất", "nav-logout", ThemeManager.TEXT_PRIMARY);
        btnLogout.addActionListener(e -> doLogout());

        footerPanel.add(btnChangePw, "h 40!");
        footerPanel.add(btnLogout, "h 40!");
        sidebar.add(footerPanel, "growx, aligny bottom");

        // Content Area on Soft Ice-Gray Canvas
        UiUtils.applyCanvasBackground(contentCards);

        add(sidebar, BorderLayout.WEST);
        add(contentCards, BorderLayout.CENTER);
    }

    private void registerPanel(JPanel navList, String key, String label, String svgName, JPanel panel, Runnable refresher) {
        contentCards.add(panel, key);
        refreshers.put(key, refresher);

        JButton btn = new JButton(label);
        btn.setHorizontalAlignment(SwingConstants.LEFT);
        btn.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        btn.setForeground(ThemeManager.TEXT_PRIMARY);
        btn.setIcon(UiUtils.svgIcon(svgName, 22));
        btn.setIconTextGap(12);
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.putClientProperty(FlatClientProperties.STYLE, NAV_IDLE_STYLE);
        btn.addActionListener(e -> switchCard(key));

        navButtons.put(key, btn);
        navList.add(btn, "h 42!");
    }

    private JButton sidebarFooterButton(String text, String svgName, Color textColor) {
        JButton btn = new JButton(text);
        btn.setHorizontalAlignment(SwingConstants.LEFT);
        btn.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        btn.setForeground(textColor);
        btn.setIcon(UiUtils.svgIcon(svgName, 21));
        btn.setIconTextGap(12);
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.putClientProperty(FlatClientProperties.STYLE, NAV_IDLE_STYLE);
        return btn;
    }

    private void switchCard(String key) {
        activeCard = key;
        cardLayout.show(contentCards, key);
        for (Map.Entry<String, JButton> entry : navButtons.entrySet()) {
            boolean isActive = entry.getKey().equals(key);
            JButton btn = entry.getValue();
            btn.putClientProperty(FlatClientProperties.STYLE, isActive ? NAV_ACTIVE_STYLE : NAV_IDLE_STYLE);
            btn.setFont(new Font("Segoe UI", isActive ? Font.BOLD : Font.PLAIN, 14));
            btn.setForeground(isActive ? ThemeManager.SIDEBAR_ACTIVE_FG : ThemeManager.TEXT_PRIMARY);
        }
        Runnable refresher = refreshers.get(key);
        if (refresher != null) {
            refresher.run();
        }
    }

    private void subscribeEvents() {
        context.getEventBus().subscribe(AppEvents.ShiftChangedEvent.class, e -> SwingUtilities.invokeLater(this::updateShiftBadge));
        context.getEventBus().subscribe(AppEvents.InventoryChangedEvent.class, e -> SwingUtilities.invokeLater(() -> {
            if ("DASHBOARD".equals(activeCard) || "CATALOG".equals(activeCard)) {
                Runnable r = refreshers.get(activeCard);
                if (r != null) r.run();
            }
        }));
    }

    private void updateShiftBadge() {
        if (currentUser.role() == Role.WAREHOUSE_STAFF) {
            lblShiftBadge.setText("● Bộ phận Kho hàng");
            lblShiftBadge.setForeground(ThemeManager.BRAND_PRIMARY);
            return;
        }
        AsyncTask.run(null, () -> context.getShiftService().getCurrentOpenShift().orElse(null), shift -> {
            if (shift != null) {
                lblShiftBadge.setText("● Ca mở: " + shift.shiftCode());
                lblShiftBadge.setForeground(ThemeManager.SUCCESS_GREEN);
            } else {
                lblShiftBadge.setText("○ Chưa mở ca thu ngân");
                lblShiftBadge.setForeground(ThemeManager.WARNING_AMBER);
            }
        });
    }

    private void openChangePasswordDialog() {
        JPasswordField txtOld = new JPasswordField();
        JPasswordField txtNew = new JPasswordField();
        JPasswordField txtConfirm = new JPasswordField();
        txtOld.putClientProperty(FlatClientProperties.STYLE, "arc: 8; showRevealButton: true");
        txtNew.putClientProperty(FlatClientProperties.STYLE, "arc: 8; showRevealButton: true");
        txtConfirm.putClientProperty(FlatClientProperties.STYLE, "arc: 8; showRevealButton: true");

        JPanel form = new JPanel(new MigLayout("insets 0, gap 12, wrap 1, fillx", "[grow, fill]"));
        form.add(StyledDialog.fieldGroup("Mật khẩu hiện tại", txtOld));
        form.add(StyledDialog.fieldGroup("Mật khẩu mới (tối thiểu 6 ký tự)", txtNew));
        form.add(StyledDialog.fieldGroup("Xác nhận mật khẩu mới", txtConfirm));

        if (!StyledDialog.showConfirmForm(this, "Đổi mật khẩu tài khoản", form, "Cập nhật mật khẩu", "Huỷ bỏ", 440)) {
            return;
        }
        String newPw = new String(txtNew.getPassword());
        if (!newPw.equals(new String(txtConfirm.getPassword()))) {
            JOptionPane.showMessageDialog(this, "Xác nhận mật khẩu mới không khớp!", "Lỗi", JOptionPane.WARNING_MESSAGE);
            return;
        }
        AsyncTask.runVoid(this,
                () -> context.getAuthService().changePassword(new String(txtOld.getPassword()), newPw),
                () -> JOptionPane.showMessageDialog(this, "Đổi mật khẩu thành công!", "Thành công", JOptionPane.INFORMATION_MESSAGE));
    }

    private void doLogout() {
        int confirm = JOptionPane.showConfirmDialog(this, "Bạn có chắc muốn đăng xuất khỏi hệ thống?", "Đăng xuất", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;
        context.getAuthService().logout();
        LoginFrame login = new LoginFrame(context);
        login.setVisible(true);
        dispose();
    }

    private static String defaultCardForRole(Role role) {
        return switch (role) {
            case SALES_STAFF -> "POS";
            case WAREHOUSE_STAFF -> "CATALOG";
            case ADMIN -> "DASHBOARD";
        };
    }
}
