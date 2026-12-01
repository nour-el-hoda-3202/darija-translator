package ma.darija.translator.llm;

import ma.darija.translator.config.AppConfig;

import java.time.Duration;

/** Creates the {@link LlmClient} selected by the {@code llm.provider} setting. */
public final class LlmClientFactory {

    private LlmClientFactory() {
    }

    public static LlmClient create(AppConfig config) {
        Duration timeout = Duration.ofSeconds(config.getInt("llm.timeout-seconds", 60));
        String provider = config.get("llm.provider", "gemini").toLowerCase();
        return switch (provider) {
            case "gemini" -> new GeminiClient(
                    config.get("gemini.base-url", "https://generativelanguage.googleapis.com/v1beta"),
                    config.get("gemini.api-key"),
                    config.get("gemini.model", "gemini-2.5-flash"),
                    timeout);
            case "ollama" -> new OllamaClient(
                    config.get("ollama.base-url", "http://localhost:11434"),
                    config.get("ollama.model", "qwen2.5:3b"),
                    timeout);
            default -> throw new IllegalArgumentException(
                    "Unknown llm.provider '" + provider + "' (expected gemini or ollama)");
        };
    }
}
