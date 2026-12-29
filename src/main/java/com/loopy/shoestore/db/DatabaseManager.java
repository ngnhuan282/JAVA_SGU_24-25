package com.loopy.shoestore.db;

import com.loopy.shoestore.config.AppConfig;
import com.mysql.cj.jdbc.AbandonedConnectionCleanupThread;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Manages the HikariCP JDBC connection pool lifecycle.
 */
public final class DatabaseManager implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(DatabaseManager.class);

    private final HikariDataSource dataSource;

    public DatabaseManager(AppConfig config) {
        HikariConfig hikari = new HikariConfig();
        hikari.setPoolName("loopy-hikari-pool");
        hikari.setJdbcUrl(config.getJdbcUrl());
        hikari.setUsername(config.getDbUsername());
        hikari.setPassword(config.getDbPassword());
        hikari.setMaximumPoolSize(config.getPoolMaxSize());
        hikari.setMinimumIdle(config.getPoolMinIdle());
        hikari.setConnectionTimeout(config.getConnectionTimeoutMs());
        hikari.setIdleTimeout(config.getIdleTimeoutMs());
        hikari.setMaxLifetime(config.getMaxLifetimeMs());
        hikari.setConnectionTestQuery("SELECT 1");

        // Recommended MySQL connector optimizations for HikariCP
        hikari.addDataSourceProperty("cachePrepStmts", "true");
        hikari.addDataSourceProperty("prepStmtCacheSize", "250");
        hikari.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
        hikari.addDataSourceProperty("useServerPrepStmts", "true");

        this.dataSource = new HikariDataSource(hikari);
        log.info("Initialized HikariCP connection pool for {}", sanitizeJdbcUrl(config.getJdbcUrl()));
    }

    public DataSource getDataSource() {
        return dataSource;
    }

    public Connection getConnection() throws SQLException {
        return dataSource.getConnection();
    }

    public boolean isHealthy() {
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT 1");
             ResultSet rs = ps.executeQuery()) {
            return rs.next() && rs.getInt(1) == 1;
        } catch (SQLException e) {
            log.error("Database health check failed: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public void close() {
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
            log.info("HikariCP connection pool closed.");
        }
    }

    /**
     * Stops MySQL Connector/J's JVM-wide abandoned-connection cleanup thread on final app exit.
     */
    public static void shutdownDriverCleanupThread() {
        AbandonedConnectionCleanupThread.checkedShutdown();
    }

    private static String sanitizeJdbcUrl(String url) {
        int queryIdx = url.indexOf('?');
        return queryIdx > 0 ? url.substring(0, queryIdx) : url;
    }
}
