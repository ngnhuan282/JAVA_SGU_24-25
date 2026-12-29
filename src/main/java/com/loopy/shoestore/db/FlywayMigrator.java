package com.loopy.shoestore.db;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;

/**
 * Executes versioned SQL migrations from classpath:db/migration on application startup.
 */
public final class FlywayMigrator {

    private static final Logger log = LoggerFactory.getLogger(FlywayMigrator.class);

    private final DataSource dataSource;

    public FlywayMigrator(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public MigrateResult migrate() {
        log.info("Running Flyway database migrations...");
        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .validateMigrationNaming(true)
                .load();

        MigrateResult result = flyway.migrate();
        String activeVersion = resolveVersion(result);
        log.info(
                "Flyway migration completed: {} migration(s) executed, current schema version = {}",
                result.migrationsExecuted,
                activeVersion
        );
        return result;
    }

    public static String resolveVersion(MigrateResult result) {
        if (result == null) {
            return "unknown";
        }
        if (result.targetSchemaVersion != null && !result.targetSchemaVersion.isBlank()) {
            return result.targetSchemaVersion;
        }
        if (result.initialSchemaVersion != null && !result.initialSchemaVersion.isBlank()) {
            return result.initialSchemaVersion;
        }
        return "0";
    }
}
