package com.buildledger.project;

import java.math.BigDecimal;

/** A construction project and its budget, including approved changes. */
public record Project(
        long id,
        String name,
        BigDecimal originalBudget,
        BigDecimal approvedChanges,
        BigDecimal currentBudget) {
}
