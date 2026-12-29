package com.loopy.shoestore.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

/**
 * Loads application configuration with precedence:
 * System Environment Variables > local .env file > classpath application.properties.
 */
public final class AppConfig {

    private static final Logger log = LoggerFactory.getLogger(AppConfig.class);

    private final String appName;
    private final String appVersion;
    private final String jdbcUrl;
    private final String dbUsername;
    private final String dbPassword;
    private final int poolMaxSize;
    private final int poolMinIdle;
    private final long connectionTimeoutMs;
    private final long idleTimeoutMs;
    private final long maxLifetimeMs;
    private final String vietQrBankBin;
    private final String vietQrAccountNo;
    private final String vietQrAccountName;

    private AppConfig(
            String appName,
            String appVersion,
            String jdbcUrl,
            String dbUsername,
            String dbPassword,
            int poolMaxSize,
            int poolMinIdle,
            long connectionTimeoutMs,
            long idleTimeoutMs,
            long maxLifetimeMs,
            String vietQrBankBin,
            String vietQrAccountNo,
            String vietQrAccountName
    ) {
        this.appName = appName;
        this.appVersion = appVersion;
        this.jdbcUrl = jdbcUrl;
        this.dbUsername = dbUsername;
        this.dbPassword = dbPassword;
        this.poolMaxSize = poolMaxSize;
        this.poolMinIdle = poolMinIdle;
        this.connectionTimeoutMs = connectionTimeoutMs;
        this.idleTimeoutMs = idleTimeoutMs;
        this.maxLifetimeMs = maxLifetimeMs;
        this.vietQrBankBin = vietQrBankBin;
        this.vietQrAccountNo = vietQrAccountNo;
        this.vietQrAccountName = vietQrAccountName;
    }

    public static AppConfig load() {
        return load(Path.of(".env"), System.getenv());
    }

    public static AppConfig load(Path dotEnvPath, Map<String, String> systemEnv) {
        Properties props = loadClasspathProperties("/application.properties");
        Map<String, String> dotEnv = loadDotEnv(dotEnvPath);

        String appName = props.getProperty("app.name", "Loopy Shoe Store POS");
        String appVersion = props.getProperty("app.version", "2.0.0-SNAPSHOT");

        String dbHost = resolve("DB_HOST", "db.host", "localhost", systemEnv, dotEnv, props);
        String dbPort = resolve("DB_PORT", "db.port", "3307", systemEnv, dotEnv, props);
        String dbName = resolve("DB_NAME", "db.name", "loopy_shoe_store", systemEnv, dotEnv, props);
        String dbUser = resolve("DB_USERNAME", "db.username", "loopy_user", systemEnv, dotEnv, props);
        String dbPass = resolve("DB_PASSWORD", "db.password", "loopy_secret_2026", systemEnv, dotEnv, props);

        String explicitUrl = resolve("DB_URL", "db.url", "", systemEnv, dotEnv, props);
        String jdbcUrl = !explicitUrl.isBlank()
                ? explicitUrl
                : buildMySqlJdbcUrl(dbHost, dbPort, dbName);

        int poolMaxSize = parseInt(resolve("DB_POOL_MAX_SIZE", "db.pool.max-size", "10", systemEnv, dotEnv, props), 10);
        int poolMinIdle = parseInt(resolve("DB_POOL_MIN_IDLE", "db.pool.min-idle", "2", systemEnv, dotEnv, props), 2);
        long connTimeout = parseLong(resolve("DB_POOL_CONN_TIMEOUT_MS", "db.pool.connection-timeout-ms", "10000", systemEnv, dotEnv, props), 10_000L);
        long idleTimeout = parseLong(resolve("DB_POOL_IDLE_TIMEOUT_MS", "db.pool.idle-timeout-ms", "300000", systemEnv, dotEnv, props), 300_000L);
        long maxLifetime = parseLong(resolve("DB_POOL_MAX_LIFETIME_MS", "db.pool.max-lifetime-ms", "1800000", systemEnv, dotEnv, props), 1_800_000L);

        String bankBin = resolve("VIETQR_BANK_BIN", "vietqr.bank-bin", "970422", systemEnv, dotEnv, props);
        String accountNo = resolve("VIETQR_ACCOUNT_NO", "vietqr.account-no", "0123456789", systemEnv, dotEnv, props);
        String accountName = resolve("VIETQR_ACCOUNT_NAME", "vietqr.account-name", "LOOPY SHOE STORE", systemEnv, dotEnv, props);

        return new AppConfig(
                appName,
                appVersion,
                jdbcUrl,
                dbUser,
                dbPass,
                poolMaxSize,
                poolMinIdle,
                connTimeout,
                idleTimeout,
                maxLifetime,
                bankBin,
                accountNo,
                accountName
        );
    }

    /**
     * Convenience factory for integration tests (e.g., Testcontainers).
     */
    public static AppConfig forDatabase(String jdbcUrl, String username, String password) {
        return new AppConfig(
                "Loopy Shoe Store POS (Test)",
                "test",
                jdbcUrl,
                username,
                password,
                12,
                2,
                10_000L,
                60_000L,
                300_000L,
                "970422",
                "0123456789",
                "LOOPY SHOE STORE"
        );
    }

    public static String buildMySqlJdbcUrl(String host, String port, String database) {
        return String.format(
                "jdbc:mysql://%s:%s/%s?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Ho_Chi_Minh&allowPublicKeyRetrieval=true&useSSL=false",
                host, port, database
        );
    }

    private static Properties loadClasspathProperties(String resourcePath) {
        Properties props = new Properties();
        try (InputStream is = AppConfig.class.getResourceAsStream(resourcePath)) {
            if (is != null) {
                props.load(is);
            } else {
                log.warn("Classpath configuration '{}' not found; falling back to defaults/env.", resourcePath);
            }
        } catch (IOException e) {
            log.warn("Failed to read '{}': {}", resourcePath, e.getMessage());
        }
        return props;
    }

    private static Map<String, String> loadDotEnv(Path path) {
        Map<String, String> values = new HashMap<>();
        if (path == null || !Files.isRegularFile(path)) {
            return values;
        }
        try {
            for (String rawLine : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                String line = rawLine.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                int eq = line.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String key = line.substring(0, eq).trim();
                String val = line.substring(eq + 1).trim();
                if ((val.startsWith("\"") && val.endsWith("\"")) || (val.startsWith("'") && val.endsWith("'"))) {
                    val = val.substring(1, val.length() - 1);
                }
                values.put(key, val);
            }
        } catch (IOException e) {
            log.warn("Failed to read .env file at '{}': {}", path, e.getMessage());
        }
        return values;
    }

    private static String resolve(
            String envKey,
            String propKey,
            String defaultValue,
            Map<String, String> systemEnv,
            Map<String, String> dotEnv,
            Properties props
    ) {
        if (systemEnv != null && systemEnv.containsKey(envKey) && !systemEnv.get(envKey).isBlank()) {
            return systemEnv.get(envKey).trim();
        }
        if (dotEnv.containsKey(envKey) && !dotEnv.get(envKey).isBlank()) {
            return dotEnv.get(envKey).trim();
        }
        String propValue = props.getProperty(propKey);
        if (propValue != null && !propValue.isBlank()) {
            return propValue.trim();
        }
        return defaultValue;
    }

    private static int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static long parseLong(String value, long fallback) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public String getAppName() {
        return appName;
    }

    public String getAppVersion() {
        return appVersion;
    }

    public String getJdbcUrl() {
        return jdbcUrl;
    }

    public String getDbUsername() {
        return dbUsername;
    }

    public String getDbPassword() {
        return dbPassword;
    }

    public int getPoolMaxSize() {
        return poolMaxSize;
    }

    public int getPoolMinIdle() {
        return poolMinIdle;
    }

    public long getConnectionTimeoutMs() {
        return connectionTimeoutMs;
    }

    public long getIdleTimeoutMs() {
        return idleTimeoutMs;
    }

    public long getMaxLifetimeMs() {
        return maxLifetimeMs;
    }

    public String getVietQrBankBin() {
        return vietQrBankBin;
    }

    public String getVietQrAccountNo() {
        return vietQrAccountNo;
    }

    public String getVietQrAccountName() {
        return vietQrAccountName;
    }
}
