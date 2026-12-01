package ma.darija.translator.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/**
 * Application configuration.
 * <p>
 * Resolution order for a key such as {@code llm.provider} (highest priority first):
 * <ol>
 *   <li>JVM system property {@code -Dllm.provider=...}</li>
 *   <li>Environment variable {@code LLM_PROVIDER}</li>
 *   <li>External file {@code ./application.properties} (if present)</li>
 *   <li>Classpath {@code application.properties}</li>
 * </ol>
 */
public final class AppConfig {

    private final Properties props;

    private AppConfig(Properties props) {
        this.props = props;
    }

    public static AppConfig load() {
        Properties p = new Properties();
        try (InputStream in = AppConfig.class.getResourceAsStream("/application.properties")) {
            if (in != null) {
                p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read classpath application.properties", e);
        }
        Path external = Path.of("application.properties");
        if (Files.isRegularFile(external)) {
            try (var reader = Files.newBufferedReader(external, StandardCharsets.UTF_8)) {
                p.load(reader);
            } catch (IOException e) {
                throw new IllegalStateException("Cannot read ./application.properties", e);
            }
        }
        return new AppConfig(p);
    }

    /** Builds a configuration from explicit values (used by tests). */
    public static AppConfig of(Map<String, String> values) {
        Properties p = new Properties();
        p.putAll(values);
        return new AppConfig(p);
    }

    public String get(String key, String defaultValue) {
        String sys = System.getProperty(key);
        if (notBlank(sys)) return sys.trim();
        String env = System.getenv(key.toUpperCase().replace('.', '_').replace('-', '_'));
        if (notBlank(env)) return env.trim();
        String val = props.getProperty(key);
        return notBlank(val) ? val.trim() : defaultValue;
    }

    public String get(String key) {
        return get(key, null);
    }

    public int getInt(String key, int defaultValue) {
        String v = get(key);
        return v == null ? defaultValue : Integer.parseInt(v);
    }

    /**
     * Users are declared as {@code auth.users=alice:secret1,bob:secret2}.
     */
    public Map<String, String> users() {
        Map<String, String> users = new LinkedHashMap<>();
        String raw = get("auth.users", "");
        for (String entry : raw.split(",")) {
            int idx = entry.indexOf(':');
            if (idx > 0) {
                users.put(entry.substring(0, idx).trim(), entry.substring(idx + 1).trim());
            }
        }
        return users;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
