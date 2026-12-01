package ma.darija.translator.rest.dto;

/** JSON answer of the translation endpoint. */
public record TranslationResponse(
        String sourceText,
        String translation,
        String sourceLanguage,
        String targetLanguage,
        String script,
        String model,
        long durationMs,
        String user) {
}
