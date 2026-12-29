package com.buildledger.changeorder;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** A request to change a project's budget. A negative amount is a credit. */
public record ChangeOrder(
        long id,
        long projectId,
        String requestedBy,
        String description,
        BigDecimal amount,
        Status status,
        OffsetDateTime createdAt) {
}
