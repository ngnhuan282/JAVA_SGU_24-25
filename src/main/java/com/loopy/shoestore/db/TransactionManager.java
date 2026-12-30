package com.loopy.shoestore.db;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * ThreadLocal-based JDBC transaction manager supporting multi-repository ACID operations
 * and transparent nested transaction participation without an ORM/Spring container.
 */
public class TransactionManager {

    private static final Logger log = LoggerFactory.getLogger(TransactionManager.class);

    private final DataSource dataSource;
    private final ThreadLocal<Connection> currentConnection = new ThreadLocal<>();

    public TransactionManager(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource must not be null");
    }

    @FunctionalInterface
    public interface SqlCallback<T> {
        T execute(Connection connection) throws SQLException;
    }

    @FunctionalInterface
    public interface SqlVoidCallback {
        void execute(Connection connection) throws SQLException;
    }

    /**
     * Executes an action inside a JDBC transaction.
     * If a transaction is already active on the current thread, participates in the existing transaction.
     */
    public <T> T executeInTransaction(Supplier<T> action) {
        if (isTransactionActive()) {
            return action.get();
        }

        Connection conn = null;
        try {
            conn = dataSource.getConnection();
            conn.setAutoCommit(false);
            currentConnection.set(conn);

            T result = action.get();
            conn.commit();
            return result;
        } catch (RuntimeException ex) {
            rollbackQuietly(conn, ex);
            throw ex;
        } catch (Exception ex) {
            rollbackQuietly(conn, ex);
            throw new DataAccessException("Transaction failed and was rolled back", ex);
        } finally {
            cleanupTransactionConnection(conn);
        }
    }

    public void executeInTransactionWithoutResult(Runnable action) {
        executeInTransaction(() -> {
            action.run();
            return null;
        });
    }

    /**
     * Executes a JDBC operation using the active transactional connection if present,
     * or borrows and automatically closes a standalone connection otherwise.
     */
    public <T> T withConnection(SqlCallback<T> callback) {
        Connection txConn = currentConnection.get();
        if (txConn != null) {
            try {
                return callback.execute(txConn);
            } catch (SQLException e) {
                throw new DataAccessException("SQL error inside active transaction", e);
            }
        }

        try (Connection conn = dataSource.getConnection()) {
            return callback.execute(conn);
        } catch (SQLException e) {
            throw new DataAccessException("SQL error on standalone connection", e);
        }
    }

    public void withConnectionVoid(SqlVoidCallback callback) {
        withConnection(conn -> {
            callback.execute(conn);
            return null;
        });
    }

    public boolean isTransactionActive() {
        return currentConnection.get() != null;
    }

    private void rollbackQuietly(Connection conn, Exception original) {
        if (conn == null) {
            return;
        }
        try {
            conn.rollback();
            log.warn("Transaction rolled back due to: {}", original.getMessage());
        } catch (SQLException rollbackEx) {
            original.addSuppressed(rollbackEx);
            log.error("Failed to rollback transaction cleanly", rollbackEx);
        }
    }

    private void cleanupTransactionConnection(Connection conn) {
        currentConnection.remove();
        if (conn == null) {
            return;
        }
        try {
            conn.setAutoCommit(true);
        } catch (SQLException e) {
            log.warn("Failed to reset autoCommit on connection: {}", e.getMessage());
        }
        try {
            conn.close();
        } catch (SQLException e) {
            log.warn("Failed to close transactional connection: {}", e.getMessage());
        }
    }
}
