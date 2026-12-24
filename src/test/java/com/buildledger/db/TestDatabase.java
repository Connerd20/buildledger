package com.buildledger.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/** Opens connections as the same limited user the API will use. */
final class TestDatabase {

    private TestDatabase() {
    }

    static Connection connect() throws SQLException {
        Connection db = DriverManager.getConnection(
                System.getenv("BUILDLEDGER_DB_URL"),
                "buildledger_app",
                System.getenv("BUILDLEDGER_DB_PASSWORD"));
        db.setAutoCommit(false);
        try (var statement = db.createStatement()) {
            statement.execute("alter session set current_schema = buildledger_owner");
        }
        return db;
    }
}
