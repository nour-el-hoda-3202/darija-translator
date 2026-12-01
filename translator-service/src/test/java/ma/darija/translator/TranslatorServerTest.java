package ma.darija.translator;

import ma.darija.translator.llm.LlmClient;
import ma.darija.translator.security.UserStore;
import ma.darija.translator.service.TranslationService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end test: embedded Tomcat + Jersey + Jakarta Authentication, with a
 * fake LLM so that no network/API key is needed.
 */
class TranslatorServerTest {

    /** Fake LLM: "translates" by returning a fixed Darija sentence wrapped in quotes. */
    static final LlmClient FAKE_LLM = new LlmClient() {
        @Override
        public String generate(String systemInstruction, String userPrompt) {
            return "\"سلام، كيداير؟\"";
        }

        @Override
        public String name() {
            return "fake/test";
        }
    };

    static TranslatorServer server;
    static String base;
    static final HttpClient HTTP = HttpClient.newHttpClient();

    @BeforeAll
    static void start() throws Exception {
        server = new TranslatorServer(0, new TranslationService(FAKE_LLM, 100),
                new UserStore(Map.of("darija", "secret")), "Test");
        server.start();
        base = "http://localhost:" + server.port() + "/api";
    }

    @AfterAll
    static void stop() throws Exception {
        server.stop();
    }

    private static String basic(String user, String pwd) {
        return "Basic " + Base64.getEncoder().encodeToString((user + ":" + pwd).getBytes(StandardCharsets.UTF_8));
    }

    private static HttpResponse<String> post(String json, String auth) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + "/translator/translate"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json));
        if (auth != null) b.header("Authorization", auth);
        return HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    @Test
    void healthIsPublic() throws Exception {
        HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(base + "/health")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, r.statusCode());
        assertTrue(r.body().contains("UP"));
    }

    @Test
    void translateWithoutCredentialsIsRejected() throws Exception {
        HttpResponse<String> r = post("{\"text\":\"Hello\"}", null);
        assertEquals(401, r.statusCode());
        assertTrue(r.headers().firstValue("WWW-Authenticate").orElse("").startsWith("Basic"));
    }

    @Test
    void translateWithWrongPasswordIsRejected() throws Exception {
        assertEquals(401, post("{\"text\":\"Hello\"}", basic("darija", "wrong")).statusCode());
    }

    @Test
    void ajaxClientsGet401WithoutBrowserChallenge() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(base + "/translator/translate"))
                .header("Content-Type", "application/json")
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Authorization", basic("darija", "wrong"))
                .POST(HttpRequest.BodyPublishers.ofString("{\"text\":\"Hello\"}")).build();
        HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(401, r.statusCode());
        assertTrue(r.headers().firstValue("WWW-Authenticate").isEmpty());
    }

    @Test
    void batchEndpointTranslatesEverySegment() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(base + "/translator/translate-batch"))
                .header("Content-Type", "application/json")
                .header("Authorization", basic("darija", "secret"))
                .POST(HttpRequest.BodyPublishers.ofString("{\"texts\":[\"Hello\",\"How are you?\"]}")).build();
        HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, r.statusCode(), r.body());
        assertTrue(r.body().contains("\"translations\":[\"سلام، كيداير؟\",\"سلام، كيداير؟\"]"), r.body());
    }

    @Test
    void batchEndpointRequiresAuthentication() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(base + "/translator/translate-batch"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"texts\":[\"Hello\"]}")).build();
        assertEquals(401, HTTP.send(req, HttpResponse.BodyHandlers.ofString()).statusCode());
    }

    @Test
    void translateWithValidCredentials() throws Exception {
        HttpResponse<String> r = post("{\"text\":\"Hello, how are you?\",\"sourceLanguage\":\"English\"}",
                basic("darija", "secret"));
        assertEquals(200, r.statusCode(), r.body());
        assertTrue(r.body().contains("\"translation\":\"سلام، كيداير؟\""), r.body());
        assertTrue(r.body().contains("\"user\":\"darija\""), r.body());
    }

    @Test
    void getVariantWorks() throws Exception {
        String url = base + "/translator/translate?text=" + URLEncoder.encode("Good morning", StandardCharsets.UTF_8)
                + "&script=latin";
        HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(url))
                .header("Authorization", basic("darija", "secret")).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, r.statusCode(), r.body());
        assertTrue(r.body().contains("\"script\":\"latin\""), r.body());
    }

    @Test
    void emptyTextIsBadRequest() throws Exception {
        HttpResponse<String> r = post("{\"text\":\"  \"}", basic("darija", "secret"));
        assertEquals(400, r.statusCode(), r.body());
    }

    @Test
    void tooLongTextIsBadRequest() throws Exception {
        HttpResponse<String> r = post("{\"text\":\"" + "a".repeat(150) + "\"}", basic("darija", "secret"));
        assertEquals(400, r.statusCode(), r.body());
    }
}
