package com.github.youssefmarzoukk.tinyratelimiter.api;

import com.github.youssefmarzoukk.tinyratelimiter.api.dto.ErrorResponse;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Catches all unhandled exceptions and returns clean JSON error responses.
 * Without this, Jersey spits out ugly HTML stack traces.
 */
@Provider
public class GlobalExceptionMapper implements ExceptionMapper<Throwable> {

    private static final Logger LOG = Logger.getLogger(GlobalExceptionMapper.class.getName());

    @Override
    public Response toResponse(Throwable exception) {
        if (exception instanceof WebApplicationException wae) {
            return wae.getResponse();
        }

        if (exception instanceof IllegalArgumentException) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(new ErrorResponse(400, "Bad Request", exception.getMessage()))
                    .type(MediaType.APPLICATION_JSON)
                    .build();
        }

        LOG.log(Level.WARNING, "Unhandled exception", exception);

        return Response.status(Response.Status.INTERNAL_SERVER_ERROR)
                .entity(new ErrorResponse(500, "Internal Server Error", "Something went wrong"))
                .type(MediaType.APPLICATION_JSON)
                .build();
    }
}
