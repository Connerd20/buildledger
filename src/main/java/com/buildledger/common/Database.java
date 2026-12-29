package com.buildledger.common;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/** Opens connections and makes sure each piece of work is saved completely or not at all. */
public class Database {

    /** Work to do with a connection, giving back a result. */
    public interface Work<T> {
        T run(Connection connection) throws SQLException;
    }

    private final String url;
    private final String password;

    public Database(String url, String password) {
        this.url = url;
        this.password = password;
    }

    /** Commits if the work finishes. Undoes everything if it fails. */
    public <T> T inTransaction(Work<T> work) {
        try (Connection connection = DriverManager.getConnection(url, "buildledger_app", password)) {
            connection.setAutoCommit(false);
            connection.setSchema("BUILDLEDGER_OWNER");
            try {
                T result = work.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                rollBack(connection, e);
                throw e;
            }
        } catch (SQLException e) {
            throw new DatabaseException(e);
        }
    }

    // If undoing fails too, keep the original error as the main one.
    private static void rollBack(Connection connection, Exception original) {
        try {
            connection.rollback();
        } catch (SQLException e) {
            original.addSuppressed(e);
        }
    }
}
