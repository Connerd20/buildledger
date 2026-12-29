package com.buildledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.buildledger.common.Database;
import com.buildledger.common.RequestException;
import com.buildledger.common.RequestException.Reason;
import org.junit.jupiter.api.function.Executable;

/** Shared by the tests of the Java code. */
public final class TestSupport {

    private TestSupport() {
    }

    public static Database database() {
        return new Database(
                System.getenv("BUILDLEDGER_DB_URL"), System.getenv("BUILDLEDGER_DB_PASSWORD"));
    }

    public static void assertRefused(Reason reason, String message, Executable action) {
        var error = assertThrows(RequestException.class, action);
        assertEquals(reason, error.reason());
        assertEquals(message, error.getMessage());
    }
}
