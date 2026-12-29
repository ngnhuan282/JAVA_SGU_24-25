package com.loopy.shoestore.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppConfigTest {

    @Test
    void load_usesPrecedenceSystemEnvOverDotEnvOverProperties(@TempDir Path tempDir) throws IOException {
        Path dotEnv = tempDir.resolve(".env");
        Files.writeString(dotEnv, """
                # Local overrides
                DB_HOST=dotenv-host
                DB_PORT=3308
                DB_NAME=dotenv_db
                DB_USERNAME="dotenv_user"
                """);

        Map<String, String> systemEnv = Map.of(
                "DB_HOST", "sys-host",
                "DB_PASSWORD", "sys-secret"
        );

        AppConfig config = AppConfig.load(dotEnv, systemEnv);

        assertTrue(config.getJdbcUrl().startsWith("jdbc:mysql://sys-host:3308/dotenv_db?"));
        assertEquals("dotenv_user", config.getDbUsername());
        assertEquals("sys-secret", config.getDbPassword());
        assertEquals("970422", config.getVietQrBankBin());
    }
}
