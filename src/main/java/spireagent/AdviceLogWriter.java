package spireagent;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import spireagent.ai.AdviceMode;
import spireagent.model.GameSnapshot;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class AdviceLogWriter {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();
    private static final Path LOG_PATH = Paths.get(System.getProperty("user.home"), ".spireagent", "advice.log");
    private static final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);

    private AdviceLogWriter() {
    }

    public static synchronized void append(AdviceMode mode, GameSnapshot snapshot, String response, String error) {
        try {
            Files.createDirectories(LOG_PATH.getParent());
            StringBuilder builder = new StringBuilder();
            builder.append("=== ").append(DATE_FORMAT.format(new Date())).append(" ===\n");
            builder.append("mode: ").append(mode.name()).append('\n');
            builder.append("endpoint: ").append(SpireAgentConfig.chatEndpoint()).append('\n');
            builder.append("model: ").append(SpireAgentConfig.model()).append('\n');
            if (error != null) {
                builder.append("error:\n").append(error).append('\n');
            } else {
                builder.append("response:\n").append(response).append('\n');
            }
            builder.append("snapshot:\n").append(GSON.toJson(snapshot)).append("\n\n");

            Files.write(
                LOG_PATH,
                builder.toString().getBytes(StandardCharsets.UTF_8),
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND
            );
        } catch (IOException ignored) {
            // Logging failure should never crash gameplay.
        }
    }
}
