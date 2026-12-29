package com.buildledger.web;

import com.buildledger.common.RequestException;
import com.fasterxml.jackson.core.JsonProcessingException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;

/** Turns every error into the same JSON format, without revealing internal details. */
@Provider
public class ErrorMapper implements ExceptionMapper<Throwable> {

    private static final Logger LOG = System.getLogger(ErrorMapper.class.getName());

    @Override
    public Response toResponse(Throwable error) {
        if (error instanceof RequestException refused) {
            return response(statusFor(refused.reason()), refused.getMessage());
        }
        if (error instanceof JsonProcessingException) {
            return response(400, "The request body isn't valid for this request");
        }
        // Jersey's own errors, such as an unknown address or the wrong method
        if (error instanceof WebApplicationException web && web.getResponse().getStatus() < 500) {
            var status = web.getResponse().getStatusInfo();
            return response(status.getStatusCode(), status.getReasonPhrase());
        }
        // The details go to the log, never to the caller.
        LOG.log(Level.ERROR, "Unexpected error", error);
        return response(500, "Something went wrong");
    }

    private static int statusFor(RequestException.Reason reason) {
        return switch (reason) {
            case INVALID_INPUT -> 400;
            case NOT_ALLOWED -> 403;
            case NOT_FOUND -> 404;
            case WRONG_STATUS -> 409;
        };
    }

    private static Response response(int status, String message) {
        return Response.status(status)
                .type(MediaType.APPLICATION_JSON_TYPE)
                .entity(new ApiError(status, message))
                .build();
    }
}
