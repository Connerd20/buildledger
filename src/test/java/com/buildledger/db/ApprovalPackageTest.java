package com.buildledger.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Checks every approval rule by calling the PL/SQL package.
 * maria and sam are project managers. dana is a director.
 */
class ApprovalPackageTest {

    // Error numbers raised by the package
    private static final int ORDER_NOT_FOUND = 20001;
    private static final int USER_NOT_FOUND = 20002;
    private static final int WRONG_STATUS = 20003;
    private static final int OWN_ORDER = 20004;
    private static final int OVER_LIMIT = 20005;
    private static final int NOT_OWN_DRAFT = 20006;

    // Oracle's own error number
    private static final int DEADLOCK = 60;

    private Connection db;
    private long project;

    @BeforeEach
    void connect() throws SQLException {
        db = TestDatabase.connect();
        project = newProject();
    }

    @AfterEach
    void undoAndClose() throws SQLException {
        if (db != null) {
            db.rollback();
            db.close();
        }
    }

    // --- Allowed moves ---

    @Test
    void submitThenApproveRecordsBothSteps() throws SQLException {
        long order = draft("maria", "5000");

        call(db, "submit", order, "maria");
        call(db, "approve", order, "sam");

        assertEquals("APPROVED", statusOf(order));
        assertEquals(List.of("DRAFT>SUBMITTED by maria", "SUBMITTED>APPROVED by sam"),
                historyOf(order));
    }

    @Test
    void submitThenRejectRecordsBothSteps() throws SQLException {
        long order = submitted("maria", "5000");

        call(db, "reject", order, "sam");

        assertEquals("REJECTED", statusOf(order));
        assertEquals(List.of("DRAFT>SUBMITTED by maria", "SUBMITTED>REJECTED by sam"),
                historyOf(order));
    }

    @Test
    void budgetChangesOnlyOnApproval() throws SQLException {
        BigDecimal before = projectBudget();

        long rejected = submitted("maria", "7000");
        call(db, "reject", rejected, "sam");
        long approved = submitted("maria", "5000");
        assertEquals(before, projectBudget());

        call(db, "approve", approved, "sam");
        assertEquals(before.add(new BigDecimal("5000")), projectBudget());
    }

    // --- Blocked moves ---

    @ParameterizedTest(name = "{1} is blocked when {0}")
    @CsvSource({
        "DRAFT, approve", "DRAFT, reject",
        "SUBMITTED, submit",
        "APPROVED, submit", "APPROVED, approve", "APPROVED, reject",
        "REJECTED, submit", "REJECTED, approve", "REJECTED, reject"
    })
    void otherStatusChangesAreBlocked(String status, String action) throws SQLException {
        long order = orderWithStatus(status);

        assertRefused(WRONG_STATUS, order, () -> call(db, action, order, "dana"));
    }

    // --- Editing ---

    @Test
    void draftCanBeEdited() throws SQLException {
        long order = draft("maria", "9000");

        edit(db, order, "maria", "Bigger dock", "90000");

        assertEquals("Bigger dock 90000 DRAFT", detailsOf(order));
        assertEquals(List.of(), historyOf(order));
    }

    @ParameterizedTest
    @CsvSource({"SUBMITTED", "APPROVED", "REJECTED"})
    void onlyDraftsCanBeEdited(String status) throws SQLException {
        long order = orderWithStatus(status);

        assertRefused(WRONG_STATUS, order, () -> edit(db, order, "maria", "Changed", "90000"));
    }

    @ParameterizedTest(name = "{0} cannot edit or submit maria's draft")
    @CsvSource({"sam", "dana"})
    void onlyTheRequesterCanEditOrSubmitADraft(String user) throws SQLException {
        long order = draft("maria", "9000");

        assertRefused(NOT_OWN_DRAFT, order, () -> edit(db, order, user, "Changed", "10000"));
        assertRefused(NOT_OWN_DRAFT, order, () -> call(db, "submit", order, user));
    }

    @Test
    void editingNeedsARealOrderAndUser() throws SQLException {
        long order = draft("maria", "100");

        assertFailsWith(ORDER_NOT_FOUND, () -> edit(db, -1, "maria", "Changed", "200"));
        assertRefused(USER_NOT_FOUND, order, () -> edit(db, order, "nobody", "Changed", "200"));
    }

    @Test
    void editThatArrivesDuringASubmitIsRefused() throws Exception {
        long order = draft("maria", "9000");
        db.commit();

        try (Connection otherDb = TestDatabase.connect()) {
            call(db, "submit", order, "maria");
            var edit = errorFrom(() -> edit(otherDb, order, "maria", "Changed", "90000"));
            assertThrows(TimeoutException.class, () -> edit.get(1, TimeUnit.SECONDS));

            db.commit();

            assertEquals(WRONG_STATUS, edit.get(10, TimeUnit.SECONDS));
            otherDb.rollback();
        }
        assertEquals("Approval test 9000 SUBMITTED", detailsOf(order));
    }

    // --- Approval limits ---

    @ParameterizedTest
    @CsvSource({"10000", "-10000"})
    void projectManagerCanApproveUpToTheLimit(String amount) throws SQLException {
        long order = submitted("maria", amount);

        call(db, "approve", order, "sam");

        assertEquals("APPROVED", statusOf(order));
    }

    @ParameterizedTest
    @CsvSource({"10000.01", "-10000.01"})
    void projectManagerCannotApproveAboveTheLimit(String amount) throws SQLException {
        long order = submitted("maria", amount);

        assertRefused(OVER_LIMIT, order, () -> call(db, "approve", order, "sam"));
    }

    @Test
    void directorCanApproveAnyAmount() throws SQLException {
        long order = submitted("maria", "999999999999.99");

        call(db, "approve", order, "dana");

        assertEquals("APPROVED", statusOf(order));
    }

    @Test
    void limitDoesNotApplyToRejecting() throws SQLException {
        long order = submitted("maria", "45000");

        call(db, "reject", order, "sam");

        assertEquals("REJECTED", statusOf(order));
    }

    // --- Own orders ---

    @ParameterizedTest(name = "{0} cannot {1} their own order")
    @CsvSource({"maria, approve", "maria, reject", "dana, approve", "dana, reject"})
    void nobodyCanDecideTheirOwnOrder(String user, String action) throws SQLException {
        long order = submitted(user, "100");

        assertRefused(OWN_ORDER, order, () -> call(db, action, order, user));
    }

    // --- Things that don't exist ---

    @ParameterizedTest
    @CsvSource({"submit", "approve", "reject"})
    void unknownOrderIsRefused(String action) {
        assertFailsWith(ORDER_NOT_FOUND, () -> call(db, action, -1, "dana"));
    }

    @ParameterizedTest
    @CsvSource({"submit", "approve", "reject"})
    void unknownUserIsRefused(String action) throws SQLException {
        long order = submitted("maria", "100");

        assertRefused(USER_NOT_FOUND, order, () -> call(db, action, order, "nobody"));
    }

    // --- All or nothing ---

    @Test
    void failurePartwayThroughApprovalChangesNothing() throws Exception {
        long order = submitted("maria", "100");
        db.commit();

        // Force a real failure between the two writes. The other connection locks
        // the history table, so the approval updates the status and then gets
        // stuck. A second later the other connection asks for the order's row, so
        // each is waiting for the other. Oracle notices and fails the approval.
        try (Connection other = TestDatabase.connect()) {
            run(other, "lock table change_order_history in exclusive mode");
            var otherIsWaiting = CompletableFuture.runAsync(() -> {
                try {
                    run(other, "select id from change_orders where id = " + order + " for update");
                } catch (SQLException e) {
                    throw new CompletionException(e);
                }
            }, CompletableFuture.delayedExecutor(1, TimeUnit.SECONDS));

            assertRefused(DEADLOCK, order, () -> call(db, "approve", order, "sam"));

            db.rollback();
            otherIsWaiting.get(10, TimeUnit.SECONDS);
            other.rollback();
        }
    }

    @Test
    void onlyOneOfTwoSimultaneousApprovalsSucceeds() throws Exception {
        long order = submitted("maria", "100");
        db.commit();

        try (Connection danaDb = TestDatabase.connect()) {
            call(db, "approve", order, "sam");

            // sam hasn't committed yet, so dana's approval has to wait.
            var danaResult = errorFrom(() -> call(danaDb, "approve", order, "dana"));
            assertThrows(TimeoutException.class, () -> danaResult.get(1, TimeUnit.SECONDS));

            db.commit();

            assertEquals(WRONG_STATUS, danaResult.get(10, TimeUnit.SECONDS));
            danaDb.rollback();
        }
        assertEquals(List.of("DRAFT>SUBMITTED by maria", "SUBMITTED>APPROVED by sam"),
                historyOf(order));
    }

    // --- Helpers ---

    /** Some tests must commit, so every test gets its own project, not a demo one. */
    private long newProject() throws SQLException {
        try (var insert = db.prepareStatement(
                "insert into projects (name, original_budget) values ('Approval tests', 100000)",
                new String[] {"ID"})) {
            insert.executeUpdate();
            try (var keys = insert.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    private long draft(String requester, String amount) throws SQLException {
        try (var insert = db.prepareStatement("""
                insert into change_orders (project_id, requested_by, description, amount)
                values (?,
                        (select id from app_users where username = ?), 'Approval test', ?)
                """, new String[] {"ID"})) {
            insert.setLong(1, project);
            insert.setString(2, requester);
            insert.setBigDecimal(3, new BigDecimal(amount));
            insert.executeUpdate();
            try (var keys = insert.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    private long submitted(String requester, String amount) throws SQLException {
        long order = draft(requester, amount);
        call(db, "submit", order, requester);
        return order;
    }

    private long orderWithStatus(String status) throws SQLException {
        long order = draft("maria", "100");
        if (!status.equals("DRAFT")) {
            call(db, "submit", order, "maria");
        }
        if (status.equals("APPROVED")) {
            call(db, "approve", order, "sam");
        }
        if (status.equals("REJECTED")) {
            call(db, "reject", order, "sam");
        }
        assertEquals(status, statusOf(order));
        return order;
    }

    private static void call(Connection connection, String action, long order, String user)
            throws SQLException {
        // The action is always one of this file's own fixed words, never user input.
        try (var procedure = connection.prepareCall(
                "{call change_order_workflow." + action + "(?, ?)}")) {
            procedure.setLong(1, order);
            procedure.setString(2, user);
            procedure.execute();
        }
    }

    private static void run(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static void edit(Connection connection, long order, String user,
            String description, String amount) throws SQLException {
        try (var procedure = connection.prepareCall(
                "{call change_order_workflow.edit_draft(?, ?, ?, ?)}")) {
            procedure.setLong(1, order);
            procedure.setString(2, user);
            procedure.setString(3, description);
            procedure.setBigDecimal(4, new BigDecimal(amount));
            procedure.execute();
        }
    }

    /** Runs the action in the background and gives its Oracle error number, or 0. */
    private static CompletableFuture<Integer> errorFrom(Executable action) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                action.execute();
                return 0;
            } catch (SQLException e) {
                return e.getErrorCode();
            } catch (Throwable e) {
                throw new CompletionException(e);
            }
        });
    }

    private String detailsOf(long order) throws SQLException {
        try (var query = db.prepareStatement(
                "select description || ' ' || amount || ' ' || status from change_orders where id = ?")) {
            query.setLong(1, order);
            try (var rows = query.executeQuery()) {
                rows.next();
                return rows.getString(1);
            }
        }
    }

    private String statusOf(long order) throws SQLException {
        try (var query = db.prepareStatement("select status from change_orders where id = ?")) {
            query.setLong(1, order);
            try (var rows = query.executeQuery()) {
                rows.next();
                return rows.getString(1);
            }
        }
    }

    private List<String> historyOf(long order) throws SQLException {
        try (var query = db.prepareStatement("""
                select h.from_status || '>' || h.to_status || ' by ' || u.username
                from change_order_history h join app_users u on u.id = h.changed_by
                where h.change_order_id = ? order by h.id
                """)) {
            query.setLong(1, order);
            try (var rows = query.executeQuery()) {
                var steps = new java.util.ArrayList<String>();
                while (rows.next()) {
                    steps.add(rows.getString(1));
                }
                return steps;
            }
        }
    }

    private BigDecimal projectBudget() throws SQLException {
        try (var query = db.prepareStatement(
                "select current_budget from project_budgets where project_id = ?")) {
            query.setLong(1, project);
            try (var rows = query.executeQuery()) {
                rows.next();
                return rows.getBigDecimal(1);
            }
        }
    }

    /** The action must fail with this error and leave the order and history untouched. */
    private void assertRefused(int error, long order, Executable action) throws SQLException {
        String details = detailsOf(order);
        List<String> history = historyOf(order);

        assertFailsWith(error, action);

        assertEquals(details, detailsOf(order));
        assertEquals(history, historyOf(order));
    }

    private static void assertFailsWith(int error, Executable action) {
        SQLException thrown = assertThrows(SQLException.class, action);
        assertEquals(error, thrown.getErrorCode(), thrown.getMessage());
    }
}
