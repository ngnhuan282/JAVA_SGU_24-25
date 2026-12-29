package com.loopy.shoestore.integration;

import com.loopy.shoestore.config.AppConfig;
import com.loopy.shoestore.db.DataAccessException;
import com.loopy.shoestore.db.DatabaseManager;
import com.loopy.shoestore.db.FlywayMigrator;
import com.loopy.shoestore.db.TransactionManager;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mindrot.jbcrypt.BCrypt;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers(disabledWithoutDocker = true)
class DatabaseMigrationTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("loopy_shoe_store_test")
            .withUsername("test_user")
            .withPassword("test_pass")
            .withCommand("--character-set-server=utf8mb4", "--collation-server=utf8mb4_unicode_ci");

    private static DatabaseManager dbManager;
    private static TransactionManager txManager;

    @BeforeAll
    static void setUpDatabase() {
        AppConfig config = AppConfig.forDatabase(
                MYSQL.getJdbcUrl(),
                MYSQL.getUsername(),
                MYSQL.getPassword()
        );
        dbManager = new DatabaseManager(config);
        txManager = new TransactionManager(dbManager.getDataSource());

        MigrateResult result = new FlywayMigrator(dbManager.getDataSource()).migrate();
        assertEquals("2", result.targetSchemaVersion);
    }

    @AfterAll
    static void tearDown() {
        if (dbManager != null) {
            dbManager.close();
        }
    }

    @Test
    void databaseIsHealthyAndHasAll17SchemaTables() {
        assertTrue(dbManager.isHealthy());

        int tableCount = txManager.withConnection(conn -> {
            String sql = """
                    SELECT COUNT(*)
                    FROM information_schema.tables
                    WHERE table_schema = DATABASE()
                      AND table_name <> 'flyway_schema_history'
                    """;
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        });

        assertEquals(17, tableCount);
    }

    @Test
    void seededDemoAccountsHaveValidBcryptHashes() {
        Map<String, String> hashes = txManager.withConnection(conn -> {
            Map<String, String> map = new HashMap<>();
            try (PreparedStatement ps = conn.prepareStatement("SELECT username, password_hash FROM accounts");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    map.put(rs.getString("username"), rs.getString("password_hash"));
                }
            }
            return map;
        });

        assertTrue(hashes.containsKey("admin"));
        assertTrue(hashes.containsKey("sales"));
        assertTrue(hashes.containsKey("warehouse"));
        assertTrue(BCrypt.checkpw("admin123", hashes.get("admin")));
        assertTrue(BCrypt.checkpw("sales123", hashes.get("sales")));
        assertTrue(BCrypt.checkpw("warehouse123", hashes.get("warehouse")));
    }

    @Test
    void transactionManagerRollsBackRealMySqlWritesOnFailure() {
        assertThrows(IllegalStateException.class, () ->
                txManager.executeInTransactionWithoutResult(() -> {
                    txManager.withConnectionVoid(conn -> {
                        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO brands (name) VALUES (?)")) {
                            ps.setString(1, "RollbackTestBrand");
                            ps.executeUpdate();
                        }
                    });
                    throw new IllegalStateException("Force rollback");
                })
        );

        int count = txManager.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM brands WHERE name = ?")) {
                ps.setString(1, "RollbackTestBrand");
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt(1) : 0;
                }
            }
        });

        assertEquals(0, count);
    }

    @Test
    void productVariantsRejectNegativeStockAtDatabaseLevel() {
        assertThrows(DataAccessException.class, () ->
                txManager.withConnectionVoid(conn -> {
                    try (PreparedStatement ps = conn.prepareStatement(
                            "UPDATE product_variants SET stock_quantity = -1 WHERE id = 1"
                    )) {
                        ps.executeUpdate();
                    }
                })
        );
    }
}
