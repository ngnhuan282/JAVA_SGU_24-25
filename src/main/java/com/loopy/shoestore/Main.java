package com.loopy.shoestore;

import com.loopy.shoestore.config.AppConfig;
import com.loopy.shoestore.config.AppContext;
import com.loopy.shoestore.db.DatabaseManager;
import com.loopy.shoestore.ui.login.LoginFrame;
import com.loopy.shoestore.ui.theme.ThemeManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.util.Arrays;

/**
 * Application entry point wiring AppContext (Manual DI), FlatLaf theme, and launching LoginFrame.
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

            SwingUtilities.invokeLater(() -> {
                ThemeManager.initLight();
                LoginFrame loginFrame = new LoginFrame(managedContext);
                loginFrame.setVisible(true);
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
                    ThemeManager.initLight();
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
