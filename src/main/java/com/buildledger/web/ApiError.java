package com.buildledger.web;

/** What every error response looks like. */
public record ApiError(int status, String message) {
}
