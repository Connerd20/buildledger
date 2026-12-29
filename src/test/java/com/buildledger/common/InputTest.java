package com.buildledger.common;

import static com.buildledger.TestSupport.assertRefused;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.buildledger.common.RequestException.Reason;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Input checks need no database. */
class InputTest {

    @Test
    void textIsTrimmed() {
        assertEquals("New roof", Input.text("name", "  New roof ", 8));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void textIsRequired(String value) {
        assertRefused(Reason.INVALID_INPUT, "name is required", () -> Input.text("name", value, 8));
    }

    @Test
    void textCannotBeTooLong() {
        assertRefused(Reason.INVALID_INPUT, "name must be 8 characters or fewer",
                () -> Input.text("name", "123456789", 8));
    }

    @ParameterizedTest
    @CsvSource({"5, 5.00", "5.1, 5.10", "-5.25, -5.25", "5.1000, 5.10", "1E+3, 1000.00",
        "999999999999.99, 999999999999.99"})
    void moneyIsKeptExactly(BigDecimal value, BigDecimal expected) {
        assertEquals(expected, Input.money("amount", value));
    }

    @ParameterizedTest
    @CsvSource({
        "0.001, amount can have at most 2 decimal places",
        "10000.004, amount can have at most 2 decimal places",
        "1E-999999999, amount can have at most 2 decimal places",
        "1000000000000, amount is too large",
        "-1000000000000, amount is too large",
        "1E+999999999, amount is too large"
    })
    void badMoneyIsRefused(BigDecimal value, String message) {
        assertRefused(Reason.INVALID_INPUT, message, () -> Input.money("amount", value));
    }

    @Test
    void moneyIsRequired() {
        assertRefused(Reason.INVALID_INPUT, "amount is required", () -> Input.money("amount", null));
    }
}
