package ma.darija.translator.rest.dto;

import java.util.List;

/** Answer of the batch endpoint: {@code translations.get(i)} is the translation of {@code texts.get(i)}. */
public record BatchTranslationResponse(
        List<String> translations,
        String script,
        String model,
        long durationMs,
        String user) {
}
