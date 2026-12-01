package ma.darija.translator.rest;

import jakarta.ws.rs.ApplicationPath;
import ma.darija.translator.service.TranslationService;
import org.glassfish.jersey.jackson.JacksonFeature;
import org.glassfish.jersey.server.ResourceConfig;

/**
 * Jakarta REST application, mounted under {@code /api}.
 */
@ApplicationPath("/api")
public class TranslatorApplication extends ResourceConfig {

    public TranslatorApplication(TranslationService service) {
        register(JacksonFeature.class);
        register(new TranslatorResource(service));
        register(new HealthResource(service.modelName()));
        register(ExceptionMappers.BadRequestMapper.class);
        register(ExceptionMappers.LlmFailureMapper.class);
        register(ExceptionMappers.WebAppMapper.class);
        register(CorsFilter.class);
    }
}
