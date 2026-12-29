package com.buildledger.changeorder;

import com.buildledger.common.Database;
import com.buildledger.common.Input;
import com.buildledger.common.RequestException;
import com.buildledger.common.RequestException.Reason;
import com.buildledger.project.ProjectRepository;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/**
 * Everything the API can do with change orders. It checks the input and runs
 * each action as one transaction. The approval rules live in the database.
 */
public class ChangeOrderService {

    private static final int DESCRIPTION_LENGTH = 1000;

    private final Database database;
    private final ProjectRepository projects;
    private final ChangeOrderRepository orders;

    public ChangeOrderService(Database database, ProjectRepository projects,
            ChangeOrderRepository orders) {
        this.database = database;
        this.projects = projects;
        this.orders = orders;
    }

    public ChangeOrder create(long projectId, String username, String description,
            BigDecimal amount) {
        String checkedDescription = checkDescription(description);
        BigDecimal checkedAmount = checkAmount(amount);
        return database.inTransaction(connection -> {
            requireProject(connection, projectId);
            long userId = orders.findUserId(connection, username).orElseThrow(
                    () -> new RequestException(Reason.NOT_ALLOWED, "We don't recognize that user"));
            long id = orders.insert(connection, projectId, userId, checkedDescription, checkedAmount);
            return requireOrder(connection, id);
        });
    }

    public ChangeOrder get(long id) {
        return database.inTransaction(connection -> requireOrder(connection, id));
    }

    public List<ChangeOrder> listForProject(long projectId) {
        return database.inTransaction(connection -> {
            requireProject(connection, projectId);
            return orders.findByProject(connection, projectId);
        });
    }

    public List<HistoryEntry> history(long id) {
        return database.inTransaction(connection -> {
            requireOrder(connection, id);
            return orders.findHistory(connection, id);
        });
    }

    public ChangeOrder editDraft(long id, String username, String description, BigDecimal amount) {
        String checkedDescription = checkDescription(description);
        BigDecimal checkedAmount = checkAmount(amount);
        return database.inTransaction(connection -> {
            orders.editDraft(connection, id, username, checkedDescription, checkedAmount);
            return requireOrder(connection, id);
        });
    }

    public ChangeOrder submit(long id, String username) {
        return database.inTransaction(connection -> {
            orders.submit(connection, id, username);
            return requireOrder(connection, id);
        });
    }

    public ChangeOrder approve(long id, String username) {
        return database.inTransaction(connection -> {
            orders.approve(connection, id, username);
            return requireOrder(connection, id);
        });
    }

    public ChangeOrder reject(long id, String username) {
        return database.inTransaction(connection -> {
            orders.reject(connection, id, username);
            return requireOrder(connection, id);
        });
    }

    private static String checkDescription(String description) {
        return Input.text("description", description, DESCRIPTION_LENGTH);
    }

    private static BigDecimal checkAmount(BigDecimal amount) {
        BigDecimal checked = Input.money("amount", amount);
        if (checked.signum() == 0) {
            throw Input.invalid("amount can't be zero");
        }
        return checked;
    }

    private void requireProject(Connection connection, long id) throws SQLException {
        if (projects.find(connection, id).isEmpty()) {
            throw new RequestException(Reason.NOT_FOUND, "Project not found");
        }
    }

    private ChangeOrder requireOrder(Connection connection, long id) throws SQLException {
        return orders.find(connection, id).orElseThrow(
                () -> new RequestException(Reason.NOT_FOUND, "Change order not found"));
    }
}
