package com.buildledger.web;

import com.buildledger.common.Input;
import java.math.BigDecimal;

/** The JSON bodies the API accepts, and checks shared by the endpoints. */
final class Requests {

    record NewProject(String name, BigDecimal originalBudget) {
    }

    /** Used both to create a change order and to edit a draft. */
    record ChangeOrderDetails(String description, BigDecimal amount) {
    }

    private Requests() {
    }

    static <T> T requireBody(T body) {
        if (body == null) {
            throw Input.invalid("A JSON request body is required");
        }
        return body;
    }

    /** This is NOT security: anyone can put any name in the header. */
    static String requireUser(String username) {
        if (username == null || username.isBlank()) {
            throw Input.invalid("The X-Demo-User header is required");
        }
        return username;
    }
}
