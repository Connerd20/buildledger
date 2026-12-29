package com.buildledger.common;

/** The request can't be carried out. The message is safe to show the caller. */
public class RequestException extends RuntimeException {

    public enum Reason {
        INVALID_INPUT,
        NOT_ALLOWED,
        NOT_FOUND,
        WRONG_STATUS
    }

    private final Reason reason;

    public RequestException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
