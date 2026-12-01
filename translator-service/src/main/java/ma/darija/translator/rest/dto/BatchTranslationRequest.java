package ma.darija.translator.rest.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Body of {@code POST /api/translator/translate-batch} (used to translate a whole web page).
 *
 * @param texts          independent segments to translate (max 60)
 * @param sourceLanguage source language name or "auto"
 * @param script         "arabic" (default) or "latin"
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BatchTranslationRequest(List<String> texts, String sourceLanguage, String script) {
}
