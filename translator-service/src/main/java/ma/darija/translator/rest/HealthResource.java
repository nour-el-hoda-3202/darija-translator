package ma.darija.translator.rest;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import java.util.Map;

/** Public (unauthenticated) liveness endpoint: {@code GET /api/health}. */
@Path("/health")
public class HealthResource {

    private final String model;

    public HealthResource(String model) {
        this.model = model;
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Map<String, String> health() {
        return Map.of("status", "UP", "service", "darija-translator", "model", model);
    }
}
