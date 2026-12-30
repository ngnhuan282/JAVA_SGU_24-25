package com.loopy.shoestore.db;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionManagerTest {

    @Mock
    private DataSource dataSource;

    @Mock
    private Connection connection;

    private TransactionManager txManager;

    @BeforeEach
    void setUp() {
        txManager = new TransactionManager(dataSource);
    }

    @Test
    void executeInTransaction_commitsAndReleasesConnectionOnSuccess() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);

        String result = txManager.executeInTransaction(() -> {
            assertTrue(txManager.isTransactionActive());
            return txManager.withConnection(conn -> {
                assertSame(connection, conn);
                return "OK";
            });
        });

        assertEquals("OK", result);
        assertFalse(txManager.isTransactionActive());
        verify(dataSource, times(1)).getConnection();
        verify(connection).setAutoCommit(false);
        verify(connection).commit();
        verify(connection, never()).rollback();
        verify(connection).setAutoCommit(true);
        verify(connection).close();
    }

    @Test
    void executeInTransaction_rollsBackAndCleansUpOnRuntimeException() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);

        IllegalStateException thrown = assertThrows(IllegalStateException.class, () ->
                txManager.executeInTransactionWithoutResult(() -> {
                    assertTrue(txManager.isTransactionActive());
                    throw new IllegalStateException("Insufficient stock");
                })
        );

        assertEquals("Insufficient stock", thrown.getMessage());
        assertFalse(txManager.isTransactionActive());
        verify(connection).setAutoCommit(false);
        verify(connection, never()).commit();
        verify(connection).rollback();
        verify(connection).setAutoCommit(true);
        verify(connection).close();
    }

    @Test
    void nestedExecuteInTransaction_reusesOuterConnectionAndCommitsOnce() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);

        txManager.executeInTransactionWithoutResult(() -> {
            txManager.executeInTransactionWithoutResult(() ->
                    txManager.withConnectionVoid(conn -> assertSame(connection, conn))
            );
            assertTrue(txManager.isTransactionActive());
        });

        assertFalse(txManager.isTransactionActive());
        verify(dataSource, times(1)).getConnection();
        verify(connection, times(1)).commit();
        verify(connection, times(1)).close();
    }

    @Test
    void standaloneWithConnection_borrowsAndClosesConnectionImmediately() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);

        int value = txManager.withConnection(conn -> 42);

        assertEquals(42, value);
        assertFalse(txManager.isTransactionActive());
        verify(connection, never()).setAutoCommit(false);
        verify(connection, times(1)).close();
    }
}
