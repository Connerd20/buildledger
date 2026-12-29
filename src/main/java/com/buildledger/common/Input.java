package com.buildledger.common;

import com.buildledger.common.RequestException.Reason;
import java.math.BigDecimal;

/** Checks values from the caller before they reach the database. */
public final class Input {

    // The largest amount that fits in a NUMBER(14,2) column
    private static final BigDecimal LARGEST_AMOUNT = new BigDecimal("999999999999.99");

    private Input() {
    }

    public static String text(String name, String value, int maxLength) {
        if (value == null || value.isBlank()) {
            throw invalid(name + " is required");
        }
        String trimmed = value.strip();
        if (trimmed.length() > maxLength) {
            throw invalid(name + " must be " + maxLength + " characters or fewer");
        }
        return trimmed;
    }

    /** Oracle silently rounds extra decimals, so refuse them here instead. */
    public static BigDecimal money(String name, BigDecimal value) {
        if (value == null) {
            throw invalid(name + " is required");
        }
        if (value.abs().compareTo(LARGEST_AMOUNT) > 0) {
            throw invalid(name + " is too large");
        }
        if (value.stripTrailingZeros().scale() > 2) {
            throw invalid(name + " can have at most 2 decimal places");
        }
        return value.setScale(2);
    }

    public static RequestException invalid(String message) {
        return new RequestException(Reason.INVALID_INPUT, message);
    }
}
