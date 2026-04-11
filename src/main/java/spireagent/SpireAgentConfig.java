package spireagent;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

public final class SpireAgentConfig {
    public static final String ENV_API_KEY = "SPIREAGENT_API_KEY";
    public static final String ENV_API_BASE = "SPIREAGENT_API_BASE";
    public static final String ENV_CHAT_ENDPOINT = "SPIREAGENT_CHAT_ENDPOINT";
    public static final String ENV_MODEL = "SPIREAGENT_MODEL";
    public static final String ENV_TIMEOUT_MS = "SPIREAGENT_TIMEOUT_MS";
    public static final String ENV_MAX_TOKENS = "SPIREAGENT_MAX_TOKENS";
    public static final String ENV_TEMPERATURE = "SPIREAGENT_TEMPERATURE";

    private static final String FILE_API_KEY = "api_key";
    private static final String FILE_API_BASE = "api_base";
    private static final String FILE_CHAT_ENDPOINT = "chat_endpoint";
    private static final String FILE_MODEL = "model";
    private static final String FILE_TIMEOUT_MS = "timeout_ms";
    private static final String FILE_MAX_TOKENS = "max_tokens";
    private static final String FILE_TEMPERATURE = "temperature";

    private static final Path CONFIG_PATH = Paths.get(System.getProperty("user.home"), ".spireagent", "config.properties");
    private static Properties cachedProperties;

    private SpireAgentConfig() {
    }

    public static String configPathString() {
        return CONFIG_PATH.toString();
    }

    public static boolean hasAnyEnvironmentOverride() {
        return trim(System.getenv(ENV_API_KEY)) != null
            || trim(System.getenv(ENV_API_BASE)) != null
            || trim(System.getenv(ENV_CHAT_ENDPOINT)) != null
            || trim(System.getenv(ENV_MODEL)) != null
            || trim(System.getenv(ENV_TIMEOUT_MS)) != null
            || trim(System.getenv(ENV_MAX_TOKENS)) != null
            || trim(System.getenv(ENV_TEMPERATURE)) != null;
    }

    public static boolean hasApiKey() {
        return apiKey() != null;
    }

    public static String apiKey() {
        return envOrFile(ENV_API_KEY, FILE_API_KEY);
    }

    public static String model() {
        return trimOrDefault(envOrFile(ENV_MODEL, FILE_MODEL), "gpt-4.1-mini");
    }

    public static String chatEndpoint() {
        String explicit = envOrFile(ENV_CHAT_ENDPOINT, FILE_CHAT_ENDPOINT);
        if (explicit != null) {
            return explicit;
        }
        String base = trimOrDefault(envOrFile(ENV_API_BASE, FILE_API_BASE), "https://api.openai.com/v1");
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/chat/completions";
    }

    public static int timeoutMs() {
        return parseInt(ENV_TIMEOUT_MS, FILE_TIMEOUT_MS, 30000, 3000, 120000);
    }

    public static int maxTokens() {
        return parseInt(ENV_MAX_TOKENS, FILE_MAX_TOKENS, 600, 128, 4000);
    }

    public static float temperature() {
        String raw = envOrFile(ENV_TEMPERATURE, FILE_TEMPERATURE);
        if (raw == null) {
            return 0.2f;
        }
        try {
            float parsed = Float.parseFloat(raw);
            if (parsed < 0f) {
                return 0f;
            }
            if (parsed > 2f) {
                return 2f;
            }
            return parsed;
        } catch (NumberFormatException ignored) {
            return 0.2f;
        }
    }

    public static String apiKeyForSettings() {
        String fromEnv = trim(System.getenv(ENV_API_KEY));
        if (fromEnv != null) {
            return fromEnv;
        }
        return trim(readFileValue(FILE_API_KEY));
    }

    public static String apiBaseForSettings() {
        String fromEnv = trim(System.getenv(ENV_API_BASE));
        if (fromEnv != null) {
            return fromEnv;
        }
        return trim(readFileValue(FILE_API_BASE));
    }

    public static String modelForSettings() {
        String fromEnv = trim(System.getenv(ENV_MODEL));
        if (fromEnv != null) {
            return fromEnv;
        }
        return trim(readFileValue(FILE_MODEL));
    }

    public static synchronized void saveFromSettings(String apiKey, String apiBase, String model) throws IOException {
        Properties properties = loadProperties();
        putOrRemove(properties, FILE_API_KEY, apiKey);
        putOrRemove(properties, FILE_API_BASE, apiBase);
        putOrRemove(properties, FILE_MODEL, model);

        Files.createDirectories(CONFIG_PATH.getParent());
        try (OutputStream outputStream = Files.newOutputStream(CONFIG_PATH)) {
            properties.store(outputStream, "SpireAgent configuration");
        }
        cachedProperties = properties;
    }

    private static void putOrRemove(Properties properties, String key, String value) {
        String trimmed = trim(value);
        if (trimmed == null) {
            properties.remove(key);
        } else {
            properties.setProperty(key, trimmed);
        }
    }

    private static int parseInt(String envKey, String fileKey, int fallback, int min, int max) {
        String raw = envOrFile(envKey, fileKey);
        if (raw == null) {
            return fallback;
        }
        try {
            int value = Integer.parseInt(raw);
            if (value < min) {
                return min;
            }
            if (value > max) {
                return max;
            }
            return value;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static String envOrFile(String envKey, String fileKey) {
        String fromEnv = trim(System.getenv(envKey));
        if (fromEnv != null) {
            return fromEnv;
        }
        return trim(readFileValue(fileKey));
    }

    private static synchronized String readFileValue(String key) {
        Properties properties = loadProperties();
        return properties.getProperty(key);
    }

    private static synchronized Properties loadProperties() {
        if (cachedProperties != null) {
            return cachedProperties;
        }

        Properties properties = new Properties();
        if (Files.exists(CONFIG_PATH)) {
            try (InputStream inputStream = Files.newInputStream(CONFIG_PATH)) {
                properties.load(inputStream);
            } catch (IOException ignored) {
                // Invalid config should not crash gameplay.
            }
        }
        cachedProperties = properties;
        return properties;
    }

    private static String trimOrDefault(String input, String fallback) {
        String trimmed = trim(input);
        return trimmed == null ? fallback : trimmed;
    }

    private static String trim(String input) {
        if (input == null) {
            return null;
        }
        String trimmed = input.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
