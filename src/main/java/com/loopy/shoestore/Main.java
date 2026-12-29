package com.loopy.shoestore;

import com.formdev.flatlaf.FlatLightLaf;
import com.loopy.shoestore.config.AppConfig;
import com.loopy.shoestore.db.DatabaseManager;
import com.loopy.shoestore.db.FlywayMigrator;
import com.loopy.shoestore.db.TransactionManager;
import org.flywaydb.core.api.output.MigrateResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import java.awt.Font;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Arrays;

/**
 * Application entry point (Phase 0 Bootstrap: Config -> HikariCP -> Flyway -> Verification).
 */
public final class Main {

    private static final Logger log = LoggerFactory.getLogger(Main.class);

    private Main() {
    }

    public static void main(String[] args) {
        boolean verifyOnly = Arrays.asList(args).contains("--verify-only");
        AppConfig config = AppConfig.load();

        log.info("Starting {} v{}", config.getAppName(), config.getAppVersion());

        DatabaseManager dbManager = null;
        try {
            dbManager = new DatabaseManager(config);
            if (!dbManager.isHealthy()) {
                throw new IllegalStateException("Cannot connect to MySQL database. Make sure Docker Compose is running: docker compose up -d");
            }

            FlywayMigrator migrator = new FlywayMigrator(dbManager.getDataSource());
            MigrateResult migration = migrator.migrate();
            String schemaVersion = FlywayMigrator.resolveVersion(migration);

            TransactionManager txManager = new TransactionManager(dbManager.getDataSource());
            int variantCount = countRows(txManager, "product_variants");
            int accountCount = countRows(txManager, "accounts");
            int orderCount = countRows(txManager, "orders");

            log.info(
                    "Bootstrap OK | Schema v{} | product_variants={}, accounts={}, orders={}",
                    schemaVersion, variantCount, accountCount, orderCount
            );

            if (verifyOnly) {
                dbManager.close();
                DatabaseManager.shutdownDriverCleanupThread();
                return;
            }

            final DatabaseManager managedDb = dbManager;
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                managedDb.close();
                DatabaseManager.shutdownDriverCleanupThread();
            }, "db-shutdown"));

            SwingUtilities.invokeLater(() -> {
                FlatLightLaf.setup();
                JFrame frame = new JFrame(config.getAppName() + " — Phase 0 Ready");
                frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
                frame.setSize(640, 320);
                frame.setLocationRelativeTo(null);

                String html = String.format(
                        "<html><center><h2>%s v%s</h2>" +
                                "<p>Docker MySQL + HikariCP + Flyway (v%s) kết nối thành công!</p>" +
                                "<p>Dữ liệu mẫu sẵn sàng: %d biến thể giày | %d tài khoản | %d đơn hàng</p>" +
                                "<p><i>Sẵn sàng chuyển sang Phase 1 (Domain, Repositories & Auth)</i></p></center></html>",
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
            if (dbManager != null) {
                dbManager.close();
            }
            if (verifyOnly) {
                System.exit(1);
            } else {
                SwingUtilities.invokeLater(() -> {
                    FlatLightLaf.setup();
                    JOptionPane.showMessageDialog(
                            null,
                            "Không thể kết nối cơ sở dữ liệu MySQL.\nHãy chạy 'docker compose up -d' trước khi mở ứng dụng.\n\nChi tiết: " + ex.getMessage(),
                            "Lỗi khởi động",
                            JOptionPane.ERROR_MESSAGE
                    );
                    System.exit(1);
                });
            }
        }
    }

    private static int countRows(TransactionManager txManager, String tableName) {
        return txManager.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM " + tableName);
                 ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        });
    }
}
