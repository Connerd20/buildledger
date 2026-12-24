package com.buildledger.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Checks the tables against a real Oracle database, logged in as the same
 * limited user the API will use. Every test is rolled back, so none leaves data.
 */
class SchemaTest {

    // Oracle's own error numbers
    private static final int CHECK_FAILED = 2290;
    private static final int MISSING_PARENT = 2291;
    private static final int NO_PERMISSION = 41900;

    private Connection db;

    @BeforeEach
    void connect() throws SQLException {
        db = DriverManager.getConnection(
                System.getenv("BUILDLEDGER_DB_URL"),
                "buildledger_app",
                System.getenv("BUILDLEDGER_DB_PASSWORD"));
        db.setAutoCommit(false);
        run("alter session set current_schema = buildledger_owner");
    }

    @AfterEach
    void undoAndClose() throws SQLException {
        if (db != null) {
            db.rollback();
            db.close();
        }
    }

    @Test
    void onlyApprovedChangesAffectTheBudget() throws SQLException {
        // The demo project also has a rejected 45,000 order, which must not count.
        assertEquals(0, new BigDecimal("512000").compareTo(budgetOf("Lakeside Warehouse")));
    }

    @Test
    void budgetIsUnchangedWithoutChangeOrders() throws SQLException {
        assertEquals(0, new BigDecimal("250000").compareTo(budgetOf("Elm Street Clinic")));
    }

    @Test
    void newChangeOrderStartsAsDraftAndDoesNotAffectTheBudget() throws SQLException {
        addChangeOrder("5000");

        assertEquals("DRAFT", newOrderStatus());
        assertEquals(0, new BigDecimal("250000").compareTo(budgetOf("Elm Street Clinic")));
    }

    @Test
    void creditsAreAllowed() throws SQLException {
        addChangeOrder("-750.50");

        assertEquals("DRAFT", newOrderStatus());
    }

    @Test
    void zeroAmountIsRejected() {
        assertFailsWith(CHECK_FAILED, () -> addChangeOrder("0"));
    }

    @Test
    void projectBudgetMustBePositive() {
        assertFailsWith(CHECK_FAILED,
                () -> run("insert into projects (name, original_budget) values ('Test', 0)"));
    }

    @Test
    void changeOrderNeedsARealProject() {
        assertFailsWith(MISSING_PARENT, () -> run("""
                insert into change_orders (project_id, requested_by, description, amount)
                select -1, id, 'Test', 100 from app_users where username = 'maria'
                """));
    }

    @Test
    void appCannotCreateAnAlreadyApprovedOrder() {
        assertFailsWith(NO_PERMISSION, () -> run("""
                insert into change_orders (project_id, requested_by, description, amount, status)
                select p.id, u.id, 'Test', 100, 'APPROVED'
                from projects p cross join app_users u
                where p.name = 'Elm Street Clinic' and u.username = 'maria'
                """));
    }

    @Test
    void appCanEditDescriptionAndAmount() throws SQLException {
        addChangeOrder("5000");

        try (var update = db.createStatement()) {
            assertEquals(1, update.executeUpdate("""
                    update change_orders set description = 'Edited', amount = 6000
                    where description = 'Schema test order'
                    """));
        }
    }

    @Test
    void appCannotChangeAStatusDirectly() {
        assertFailsWith(NO_PERMISSION, () -> run("update change_orders set status = 'APPROVED'"));
    }

    @Test
    void appCannotWriteHistoryDirectly() {
        assertFailsWith(NO_PERMISSION, () -> run("""
                insert into change_order_history (change_order_id, from_status, to_status, changed_by)
                select id, 'SUBMITTED', 'APPROVED', requested_by from change_orders
                """));
    }

    @Test
    void appCannotDeleteRecords() {
        assertFailsWith(NO_PERMISSION, () -> run("delete from change_order_history"));
        assertFailsWith(NO_PERMISSION, () -> run("delete from change_orders"));
        assertFailsWith(NO_PERMISSION, () -> run("delete from projects"));
    }

    private void addChangeOrder(String amount) throws SQLException {
        try (var insert = db.prepareStatement("""
                insert into change_orders (project_id, requested_by, description, amount)
                select p.id, u.id, 'Schema test order', ?
                from projects p cross join app_users u
                where p.name = 'Elm Street Clinic' and u.username = 'maria'
                """)) {
            insert.setBigDecimal(1, new BigDecimal(amount));
            assertEquals(1, insert.executeUpdate());
        }
    }

    private String newOrderStatus() throws SQLException {
        try (var query = db.prepareStatement(
                        "select status from change_orders where description = 'Schema test order'");
                var rows = query.executeQuery()) {
            rows.next();
            return rows.getString("status");
        }
    }

    private BigDecimal budgetOf(String projectName) throws SQLException {
        try (var query = db.prepareStatement("""
                select b.current_budget
                from project_budgets b join projects p on p.id = b.project_id
                where p.name = ?
                """)) {
            query.setString(1, projectName);
            try (var rows = query.executeQuery()) {
                rows.next();
                return rows.getBigDecimal("current_budget");
            }
        }
    }

    private void run(String sql) throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute(sql);
        }
    }

    private static void assertFailsWith(int oracleError,
            org.junit.jupiter.api.function.Executable action) {
        SQLException error = assertThrows(SQLException.class, action);
        assertEquals(oracleError, error.getErrorCode(), error.getMessage());
    }
}
