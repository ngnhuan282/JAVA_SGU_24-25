package com.loopy.shoestore;

import com.formdev.flatlaf.FlatLightLaf;
import com.loopy.shoestore.config.AppConfig;
import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.db.DatabaseManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import java.awt.Font;
import java.util.Arrays;

/**
 * Application entry point wiring AppContext (Manual DI) and launching UI.
 */
public final class Main {

    private static final Logger log = LoggerFactory.getLogger(Main.class);

    private Main() {
    }

    public static void main(String[] args) {
        boolean verifyOnly = Arrays.asList(args).contains("--verify-only");
        AppConfig config = AppConfig.load();

        log.info("Starting {} v{}", config.getAppName(), config.getAppVersion());

        AppContext context = null;
        try {
            context = new AppContext(config);

            long variantCount = context.getJdbcHelper().queryForLong("SELECT COUNT(*) FROM product_variants");
            long accountCount = context.getJdbcHelper().queryForLong("SELECT COUNT(*) FROM accounts");
            long orderCount = context.getJdbcHelper().queryForLong("SELECT COUNT(*) FROM orders");

            log.info(
                    "Bootstrap OK | Schema v{} | product_variants={}, accounts={}, orders={}",
                    context.getSchemaVersion(), variantCount, accountCount, orderCount
            );

            if (verifyOnly) {
                context.close();
                DatabaseManager.shutdownDriverCleanupThread();
                return;
            }

            final AppContext managedContext = context;
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                managedContext.close();
                DatabaseManager.shutdownDriverCleanupThread();
            }, "app-shutdown"));

            final String schemaVersion = context.getSchemaVersion();
            SwingUtilities.invokeLater(() -> {
                FlatLightLaf.setup();
                JFrame frame = new JFrame(config.getAppName() + " — Phase 1 Ready");
                frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
                frame.setSize(660, 320);
                frame.setLocationRelativeTo(null);

                String html = String.format(
                        "<html><center><h2>%s v%s</h2>" +
                                "<p>AppContext + HikariCP + Flyway (v%s) kết nối thành công!</p>" +
                                "<p>Dữ liệu sẵn sàng: %d biến thể giày | %d tài khoản | %d đơn hàng</p>" +
                                "<p><i>Phase 1 (Domain, Repositories, Auth/RBAC &amp; Master Data) đã hoàn tất.</i></p></center></html>",
                        config.getAppName(), config.getAppVersion(),
                        schemaVersion, variantCount, accountCount, orderCount
                );
                JLabel label = new JLabel(html, SwingConstants.CENTER);
                label.setFont(new Font("Segoe UI", Font.PLAIN, 14));
                frame.add(label);
                frame.setVisible(true);
            });
        } catch (Exception ex) {
            log.error("Failed to bootstrap application", ex);
            if (context != null) {
                context.close();
            }
            DatabaseManager.shutdownDriverCleanupThread();
            if (verifyOnly) {
                System.exit(1);
            } else {
                SwingUtilities.invokeLater(() -> {
                    FlatLightLaf.setup();
                    JOptionPane.showMessageDialog(
                            null,
                            "Không thể khởi động ứng dụng.\nHãy chạy 'docker compose up -d' trước khi mở.\n\nChi tiết: " + ex.getMessage(),
                            "Lỗi khởi động",
                            JOptionPane.ERROR_MESSAGE
                    );
                    System.exit(1);
                });
            }
        }
    }
}
