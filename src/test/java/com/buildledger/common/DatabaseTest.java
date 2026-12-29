package com.buildledger.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.buildledger.TestSupport;
import com.buildledger.project.ProjectRepository;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DatabaseTest {

    private final Database database = TestSupport.database();
    private final ProjectRepository projects = new ProjectRepository();

    @Test
    void failedWorkIsUndone() {
        String name = "Undo test " + UUID.randomUUID();
        var failure = new IllegalStateException("Something broke after saving");

        var thrown = assertThrows(IllegalStateException.class, () -> database.inTransaction(c -> {
            projects.insert(c, name, BigDecimal.TEN);
            throw failure;
        }));

        assertSame(failure, thrown);
        var all = database.inTransaction(projects::findAll);
        assertFalse(all.stream().anyMatch(p -> p.name().equals(name)));
    }

    @Test
    void databaseErrorsAreHiddenBehindAGeneralMessage() {
        var error = assertThrows(DatabaseException.class, () -> database.inTransaction(c -> {
            try (var statement = c.createStatement()) {
                return statement.execute("select * from no_such_table");
            }
        }));

        assertEquals("Database error", error.getMessage());
    }
}
