package com.buildledger.project;

import com.buildledger.common.Database;
import com.buildledger.common.Input;
import com.buildledger.common.RequestException;
import com.buildledger.common.RequestException.Reason;
import java.math.BigDecimal;
import java.util.List;

/** Everything the API can do with projects. */
public class ProjectService {

    private static final int NAME_LENGTH = 200;

    private final Database database;
    private final ProjectRepository projects;

    public ProjectService(Database database, ProjectRepository projects) {
        this.database = database;
        this.projects = projects;
    }

    public Project create(String name, BigDecimal budget) {
        String checkedName = Input.text("name", name, NAME_LENGTH);
        BigDecimal checkedBudget = Input.money("originalBudget", budget);
        if (checkedBudget.signum() <= 0) {
            throw Input.invalid("originalBudget must be more than zero");
        }
        return database.inTransaction(connection -> {
            long id = projects.insert(connection, checkedName, checkedBudget);
            return projects.find(connection, id).orElseThrow();
        });
    }

    public Project get(long id) {
        return database.inTransaction(connection -> projects.find(connection, id))
                .orElseThrow(() -> new RequestException(Reason.NOT_FOUND, "Project not found"));
    }

    public List<Project> list() {
        return database.inTransaction(projects::findAll);
    }
}
