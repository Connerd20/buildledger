package com.buildledger.project;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** All SQL for projects. */
public class ProjectRepository {

    private static final String SELECT = """
            select p.id, p.name, b.original_budget, b.approved_changes, b.current_budget
            from projects p
            join project_budgets b on b.project_id = p.id
            """;

    public long insert(Connection connection, String name, BigDecimal budget) throws SQLException {
        try (var insert = connection.prepareStatement(
                "insert into projects (name, original_budget) values (?, ?)",
                new String[] {"ID"})) {
            insert.setString(1, name);
            insert.setBigDecimal(2, budget);
            insert.executeUpdate();
            try (var keys = insert.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public Optional<Project> find(Connection connection, long id) throws SQLException {
        try (var query = connection.prepareStatement(SELECT + "where p.id = ?")) {
            query.setLong(1, id);
            try (var rows = query.executeQuery()) {
                return rows.next() ? Optional.of(toProject(rows)) : Optional.empty();
            }
        }
    }

    public List<Project> findAll(Connection connection) throws SQLException {
        try (var query = connection.prepareStatement(SELECT + "order by p.id");
                var rows = query.executeQuery()) {
            var projects = new ArrayList<Project>();
            while (rows.next()) {
                projects.add(toProject(rows));
            }
            return projects;
        }
    }

    private static Project toProject(ResultSet row) throws SQLException {
        return new Project(
                row.getLong("id"),
                row.getString("name"),
                row.getBigDecimal("original_budget").setScale(2),
                row.getBigDecimal("approved_changes").setScale(2),
                row.getBigDecimal("current_budget").setScale(2));
    }
}
