package ma.darija.translator.rest.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Body of {@code POST /api/translator/translate}.
 *
 * @param text           text to translate (required)
 * @param sourceLanguage source language name or "auto" (optional)
 * @param script         "arabic" (default) or "latin"
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TranslationRequest(String text, String sourceLanguage, String script) {
}
