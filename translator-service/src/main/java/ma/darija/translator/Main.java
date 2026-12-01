package ma.darija.translator;

import ma.darija.translator.config.AppConfig;
import ma.darija.translator.llm.LlmClient;
import ma.darija.translator.llm.LlmClientFactory;
import ma.darija.translator.security.UserStore;
import ma.darija.translator.service.TranslationService;

import java.util.logging.Logger;

/** Entry point: {@code java -jar target/translator-service.jar}. */
public final class Main {

    private static final Logger LOG = Logger.getLogger(Main.class.getName());

    private Main() {
    }

    public static void main(String[] args) throws Exception {
        AppConfig config = AppConfig.load();

        LlmClient llm = LlmClientFactory.create(config);
        TranslationService service = new TranslationService(llm, config.getInt("translation.max-length", 5000));
        UserStore users = new UserStore(config.users());
        if (users.isEmpty()) {
            throw new IllegalStateException("No user configured: set auth.users=user:password");
        }

        int port = config.getInt("server.port", 8080);
        TranslatorServer server = new TranslatorServer(port, service, users,
                config.get("auth.realm", "DarijaTranslator"));
        server.start();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                server.stop();
            } catch (Exception ignored) {
                // shutting down anyway
            }
        }));

        LOG.info(() -> """

                ===========================================================
                 Darija Translator is running  (LLM: %s)
                 Health  : GET  http://localhost:%d/api/health
                 Endpoint: POST http://localhost:%d/api/translator/translate  [Basic auth]
                ===========================================================
                """.formatted(llm.name(), server.port(), server.port()));
        server.await();
    }
}
