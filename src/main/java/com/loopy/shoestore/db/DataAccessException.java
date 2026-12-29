package com.loopy.shoestore.db;

/**
 * Unchecked wrapper for low-level JDBC/SQL persistence errors.
 */
public class DataAccessException extends RuntimeException {

    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }

    public DataAccessException(String message) {
        super(message);
    }
}
