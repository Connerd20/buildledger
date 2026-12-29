package com.buildledger.changeorder;

import com.buildledger.common.RequestException;
import com.buildledger.common.RequestException.Reason;
import java.math.BigDecimal;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * All SQL for change orders. Edits and status changes go through the PL/SQL
 * package, which decides whether they are allowed.
 */
public class ChangeOrderRepository {

    private static final String SELECT = """
            select c.id, c.project_id, u.username, c.description, c.amount, c.status, c.created_at
            from change_orders c
            join app_users u on u.id = c.requested_by
            """;

    public OptionalLong findUserId(Connection connection, String username) throws SQLException {
        try (var query = connection.prepareStatement(
                "select id from app_users where username = ?")) {
            query.setString(1, username);
            try (var rows = query.executeQuery()) {
                return rows.next() ? OptionalLong.of(rows.getLong("id")) : OptionalLong.empty();
            }
        }
    }

    public long insert(Connection connection, long projectId, long requestedBy,
            String description, BigDecimal amount) throws SQLException {
        try (var insert = connection.prepareStatement("""
                insert into change_orders (project_id, requested_by, description, amount)
                values (?, ?, ?, ?)
                """, new String[] {"ID"})) {
            insert.setLong(1, projectId);
            insert.setLong(2, requestedBy);
            insert.setString(3, description);
            insert.setBigDecimal(4, amount);
            insert.executeUpdate();
            try (var keys = insert.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public Optional<ChangeOrder> find(Connection connection, long id) throws SQLException {
        try (var query = connection.prepareStatement(SELECT + "where c.id = ?")) {
            query.setLong(1, id);
            try (var rows = query.executeQuery()) {
                return rows.next() ? Optional.of(toChangeOrder(rows)) : Optional.empty();
            }
        }
    }

    public List<ChangeOrder> findByProject(Connection connection, long projectId)
            throws SQLException {
        try (var query = connection.prepareStatement(
                SELECT + "where c.project_id = ? order by c.id")) {
            query.setLong(1, projectId);
            try (var rows = query.executeQuery()) {
                var orders = new ArrayList<ChangeOrder>();
                while (rows.next()) {
                    orders.add(toChangeOrder(rows));
                }
                return orders;
            }
        }
    }

    public List<HistoryEntry> findHistory(Connection connection, long id) throws SQLException {
        try (var query = connection.prepareStatement("""
                select h.from_status, h.to_status, u.username, h.changed_at
                from change_order_history h
                join app_users u on u.id = h.changed_by
                where h.change_order_id = ?
                order by h.id
                """)) {
            query.setLong(1, id);
            try (var rows = query.executeQuery()) {
                var history = new ArrayList<HistoryEntry>();
                while (rows.next()) {
                    history.add(new HistoryEntry(
                            Status.valueOf(rows.getString("from_status")),
                            Status.valueOf(rows.getString("to_status")),
                            rows.getString("username"),
                            rows.getObject("changed_at", OffsetDateTime.class)));
                }
                return history;
            }
        }
    }

    public void editDraft(Connection connection, long id, String username,
            String description, BigDecimal amount) throws SQLException {
        try (var call = connection.prepareCall(
                "{call change_order_workflow.edit_draft(?, ?, ?, ?)}")) {
            call.setLong(1, id);
            call.setString(2, username);
            call.setString(3, description);
            call.setBigDecimal(4, amount);
            execute(call);
        }
    }

    public void submit(Connection connection, long id, String username) throws SQLException {
        try (var call = connection.prepareCall("{call change_order_workflow.submit(?, ?)}")) {
            changeStatus(call, id, username);
        }
    }

    public void approve(Connection connection, long id, String username) throws SQLException {
        try (var call = connection.prepareCall("{call change_order_workflow.approve(?, ?)}")) {
            changeStatus(call, id, username);
        }
    }

    public void reject(Connection connection, long id, String username) throws SQLException {
        try (var call = connection.prepareCall("{call change_order_workflow.reject(?, ?)}")) {
            changeStatus(call, id, username);
        }
    }

    private static void changeStatus(CallableStatement call, long id, String username)
            throws SQLException {
        call.setLong(1, id);
        call.setString(2, username);
        execute(call);
    }

    /** Turns the package's error numbers into errors the caller can understand. */
    private static void execute(CallableStatement call) throws SQLException {
        try {
            call.execute();
        } catch (SQLException e) {
            throw switch (e.getErrorCode()) {
                case 20001 -> new RequestException(Reason.NOT_FOUND, "Change order not found");
                case 20002 -> new RequestException(Reason.NOT_ALLOWED, "We don't recognize that user");
                case 20003 -> new RequestException(Reason.WRONG_STATUS,
                        "The change order's current status doesn't allow this");
                case 20004 -> new RequestException(Reason.NOT_ALLOWED,
                        "You can't approve or reject your own change order");
                case 20005 -> new RequestException(Reason.NOT_ALLOWED,
                        "The amount is above your approval limit");
                case 20006 -> new RequestException(Reason.NOT_ALLOWED,
                        "Only the person who created this change order can edit or submit it");
                default -> throw e;
            };
        }
    }

    private static ChangeOrder toChangeOrder(ResultSet row) throws SQLException {
        return new ChangeOrder(
                row.getLong("id"),
                row.getLong("project_id"),
                row.getString("username"),
                row.getString("description"),
                row.getBigDecimal("amount").setScale(2),
                Status.valueOf(row.getString("status")),
                row.getObject("created_at", OffsetDateTime.class));
    }
}
