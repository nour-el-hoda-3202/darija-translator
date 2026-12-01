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
 * Client for a lightweight LLM deployed locally with Ollama
 * ({@code POST /api/chat}).
 */
public class OllamaClient implements LlmClient {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final HttpClient http;
    private final String baseUrl;
    private final String model;
    private final Duration timeout;

    public OllamaClient(String baseUrl, String model, Duration timeout) {
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.model = model;
        this.timeout = timeout;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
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
        body.put("model", model);
        body.put("stream", false);
        if (json) {
            body.put("format", "json");
        }
        ArrayNode messages = body.putArray("messages");
        messages.addObject().put("role", "system").put("content", systemInstruction);
        messages.addObject().put("role", "user").put("content", userPrompt);
        // Cap the output to what a translation of this input can need: small models
        // running on CPU sometimes loop forever, which would end in a timeout.
        int maxTokens = Math.min(4096, 128 + userPrompt.length());
        body.putObject("options").put("temperature", 0.2).put("num_predict", maxTokens);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/chat"))
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                throw new LlmException("Ollama error " + response.statusCode() + ": " + response.body());
            }
            JsonNode root = JSON.readTree(response.body());
            String text = root.path("message").path("content").asText("");
            if (text.isBlank()) {
                throw new LlmException("Ollama returned an empty answer");
            }
            return text;
        } catch (java.net.http.HttpTimeoutException e) {
            throw new LlmException("Ollama did not answer within " + timeout.toSeconds() + " s (model too slow or overloaded)", e);
        } catch (IOException e) {
            throw new LlmException("Cannot reach Ollama at " + baseUrl + " (is `ollama serve` running?)", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("Ollama call interrupted", e);
        }
    }

    @Override
    public String name() {
        return "ollama/" + model;
    }
}
