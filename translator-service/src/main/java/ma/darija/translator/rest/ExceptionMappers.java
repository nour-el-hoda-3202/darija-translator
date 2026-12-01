package ma.darija.translator.rest;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import ma.darija.translator.llm.LlmException;
import ma.darija.translator.rest.dto.ErrorResponse;

import java.util.logging.Level;
import java.util.logging.Logger;

/** Translates exceptions into JSON error responses. */
public final class ExceptionMappers {

    private static final Logger LOG = Logger.getLogger(ExceptionMappers.class.getName());

    private ExceptionMappers() {
    }

    static Response json(Response.Status status, String message) {
        return Response.status(status)
                .type(MediaType.APPLICATION_JSON)
                .entity(new ErrorResponse(status.getStatusCode(), status.getReasonPhrase(), message))
                .build();
    }

    /** Invalid input -> 400 Bad Request. */
    @Provider
    public static class BadRequestMapper implements ExceptionMapper<IllegalArgumentException> {
        @Override
        public Response toResponse(IllegalArgumentException e) {
            return json(Response.Status.BAD_REQUEST, e.getMessage());
        }
    }

    /** LLM provider failure -> 502 Bad Gateway. */
    @Provider
    public static class LlmFailureMapper implements ExceptionMapper<LlmException> {
        @Override
        public Response toResponse(LlmException e) {
            LOG.log(Level.WARNING, "LLM failure: {0}", e.getMessage());
            return json(Response.Status.BAD_GATEWAY, e.getMessage());
        }
    }

    /** Keep JAX-RS standard errors (404, 405, 415...) but with a JSON body. */
    @Provider
    public static class WebAppMapper implements ExceptionMapper<WebApplicationException> {
        @Override
        public Response toResponse(WebApplicationException e) {
            Response.Status status = Response.Status.fromStatusCode(e.getResponse().getStatus());
            if (status == null) status = Response.Status.INTERNAL_SERVER_ERROR;
            return json(status, e.getMessage());
        }
    }
}
