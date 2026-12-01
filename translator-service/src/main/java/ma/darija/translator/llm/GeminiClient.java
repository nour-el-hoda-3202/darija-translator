package ma.darija.translator.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Google Gemini client using the public REST API
 * ({@code POST /v1beta/models/{model}:generateContent}).
 */
public class GeminiClient implements LlmClient {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final HttpClient http;
    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final Duration timeout;

    public GeminiClient(String baseUrl, String apiKey, String model, Duration timeout) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException(
                    "Gemini API key missing: set the GEMINI_API_KEY environment variable "
                            + "(free key at https://aistudio.google.com/apikey)");
        }
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.apiKey = apiKey;
        this.model = model;
        this.timeout = timeout;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    @Override
    public String generate(String systemInstruction, String userPrompt) throws LlmException {
        return call(systemInstruction, userPrompt, false);
    }

    @Override
    public String generateJson(String systemInstruction, String userPrompt) throws LlmException {
        return call(systemInstruction, userPrompt, true);
    }

    private String call(String systemInstruction, String userPrompt, boolean json) throws LlmException {
        ObjectNode body = JSON.createObjectNode();
        body.putObject("system_instruction").putArray("parts").addObject().put("text", systemInstruction);
        ArrayNode contents = body.putArray("contents");
        ObjectNode content = contents.addObject();
        content.put("role", "user");
        content.putArray("parts").addObject().put("text", userPrompt);
        ObjectNode generationConfig = body.putObject("generationConfig");
        generationConfig.put("temperature", 0.2);
        generationConfig.put("maxOutputTokens", 8192);
        if (json) {
            generationConfig.put("responseMimeType", "application/json");
        }
        // Translation does not need "thinking": disable it to save latency and tokens.
        generationConfig.putObject("thinkingConfig").put("thinkingBudget", 0);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/models/" + model + ":generateContent"))
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = send(request);
        // Free tier rate limit (429) or overload (503): wait and retry a couple of times.
        for (int attempt = 1; attempt <= 2 && (response.statusCode() == 429 || response.statusCode() == 503); attempt++) {
            sleep(attempt * 6_000L);
            response = send(request);
        }

        if (response.statusCode() != 200) {
            throw new LlmException("Gemini API error " + response.statusCode() + ": " + extractError(response.body()));
        }
        try {
            JsonNode root = JSON.readTree(response.body());
            JsonNode parts = root.path("candidates").path(0).path("content").path("parts");
            StringBuilder sb = new StringBuilder();
            for (JsonNode part : parts) {
                sb.append(part.path("text").asText(""));
            }
            if (sb.length() == 0) {
                String reason = root.path("candidates").path(0).path("finishReason").asText(
                        root.path("promptFeedback").path("blockReason").asText("unknown"));
                throw new LlmException("Gemini returned an empty answer (reason: " + reason + ")");
            }
            return sb.toString();
        } catch (IOException e) {
            throw new LlmException("Invalid JSON from Gemini", e);
        }
    }

    private HttpResponse<String> send(HttpRequest request) throws LlmException {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (java.net.http.HttpTimeoutException e) {
            throw new LlmException("Gemini did not answer within " + timeout.toSeconds() + " s", e);
        } catch (IOException e) {
            throw new LlmException("Cannot reach Gemini API: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("Gemini call interrupted", e);
        }
    }

    private static void sleep(long millis) throws LlmException {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("Gemini call interrupted", e);
        }
    }

    private static String extractError(String body) {
        try {
            return JSON.readTree(body).path("error").path("message").asText(body);
        } catch (IOException e) {
            return body;
        }
    }

    @Override
    public String name() {
        return "gemini/" + model;
    }
}
