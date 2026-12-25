package com.buildledger.common;

import java.sql.SQLException;

/** Something unexpected went wrong in the database. Never show the details to the caller. */
public class DatabaseException extends RuntimeException {

    public DatabaseException(SQLException cause) {
        super("Database error", cause);
    }
}
