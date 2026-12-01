package ma.darija.translator.rest;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.SecurityContext;
import ma.darija.translator.llm.LlmException;
import ma.darija.translator.rest.dto.BatchTranslationRequest;
import ma.darija.translator.rest.dto.BatchTranslationResponse;
import ma.darija.translator.rest.dto.TranslationRequest;
import ma.darija.translator.rest.dto.TranslationResponse;
import ma.darija.translator.service.TranslationService;

import java.security.Principal;
import java.util.List;

/**
 * RESTful endpoint translating text into Moroccan Arabic (Darija).
 * <p>
 * Protected by HTTP Basic authentication implemented as a Jakarta Authentication
 * {@code ServerAuthModule} (see {@code ma.darija.translator.security}).
 *
 * <pre>
 * POST /api/translator/translate   {"text":"Hello","sourceLanguage":"English","script":"arabic"}
 * GET  /api/translator/translate?text=Hello&amp;source=English&amp;script=latin
 * </pre>
 */
@Path("/translator")
@Produces(MediaType.APPLICATION_JSON)
public class TranslatorResource {

    private final TranslationService service;

    public TranslatorResource(TranslationService service) {
        this.service = service;
    }

    /** Business method: translates the text contained in the JSON body. */
    @POST
    @Path("/translate")
    @Consumes(MediaType.APPLICATION_JSON)
    public TranslationResponse translate(TranslationRequest request, @Context SecurityContext security)
            throws LlmException {
        if (request == null) {
            throw new IllegalArgumentException("JSON body with a 'text' field is required");
        }
        return doTranslate(request.text(), request.sourceLanguage(), request.script(), security);
    }

    /** Convenience variant for quick tests from a browser or cURL. */
    @GET
    @Path("/translate")
    public TranslationResponse translate(@QueryParam("text") String text,
                                         @QueryParam("source") String sourceLanguage,
                                         @QueryParam("script") String script,
                                         @Context SecurityContext security) throws LlmException {
        return doTranslate(text, sourceLanguage, script, security);
    }

    /** Translates many segments at once (used by the extension to translate a whole page). */
    @POST
    @Path("/translate-batch")
    @Consumes(MediaType.APPLICATION_JSON)
    public BatchTranslationResponse translateBatch(BatchTranslationRequest request,
                                                   @Context SecurityContext security) throws LlmException {
        if (request == null) {
            throw new IllegalArgumentException("JSON body with a 'texts' array is required");
        }
        TranslationService.Script outScript = TranslationService.Script.parse(request.script());
        long start = System.nanoTime();
        List<String> translations = service.translateBatch(request.texts(), request.sourceLanguage(), outScript);
        Principal user = security == null ? null : security.getUserPrincipal();
        return new BatchTranslationResponse(translations, outScript.name().toLowerCase(), service.modelName(),
                (System.nanoTime() - start) / 1_000_000, user == null ? null : user.getName());
    }

    private TranslationResponse doTranslate(String text, String sourceLanguage, String script,
                                            SecurityContext security) throws LlmException {
        TranslationService.Script outScript = TranslationService.Script.parse(script);
        long start = System.nanoTime();
        String translation = service.translate(text, sourceLanguage, outScript);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        Principal user = security == null ? null : security.getUserPrincipal();
        return new TranslationResponse(
                text,
                translation,
                sourceLanguage == null || sourceLanguage.isBlank() ? "auto" : sourceLanguage,
                "Moroccan Arabic (Darija)",
                outScript.name().toLowerCase(),
                service.modelName(),
                elapsedMs,
                user == null ? null : user.getName());
    }
}
