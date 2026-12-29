package com.buildledger.changeorder;

import java.time.OffsetDateTime;

/** One status change: what changed, who did it and when. */
public record HistoryEntry(
        Status fromStatus,
        Status toStatus,
        String changedBy,
        OffsetDateTime changedAt) {
}
