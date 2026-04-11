package spireagent.ai;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import spireagent.SpireAgentConfig;
import spireagent.model.GameSnapshot;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;

public final class OpenAiCompatibleClient {
    private final Gson gson = new Gson();

    public String requestAdvice(GameSnapshot snapshot, AdviceMode mode) throws IOException {
        JsonArray messages = new JsonArray();
        messages.add(message("system", AdvicePromptBuilder.systemPrompt(mode)));
        messages.add(message("user", AdvicePromptBuilder.userPrompt(snapshot, mode)));
        return sendMessages(messages);
    }

    public String requestChat(GameSnapshot snapshot, List<ChatTurn> history, String userInput) throws IOException {
        JsonArray messages = new JsonArray();
        messages.add(message("system", AdvicePromptBuilder.chatSystemPrompt()));
        messages.add(message("user", AdvicePromptBuilder.chatContextPrompt(snapshot)));

        if (history != null) {
            int from = Math.max(0, history.size() - 8);
            for (int i = from; i < history.size(); i++) {
                ChatTurn turn = history.get(i);
                if (turn == null || turn.content == null) {
                    continue;
                }
                String role = normalizeRole(turn.role);
                messages.add(message(role, turn.content));
            }
        }
        messages.add(message("user", userInput));
        return sendMessages(messages);
    }

    private String sendMessages(JsonArray messages) throws IOException {
        String apiKey = SpireAgentConfig.apiKey();
        if (apiKey == null) {
            throw new IOException("Missing API key. Configure it in Mods -> SpireAgent.");
        }

        JsonObject payload = new JsonObject();
        payload.addProperty("model", SpireAgentConfig.model());
        payload.addProperty("temperature", SpireAgentConfig.temperature());
        payload.addProperty("max_tokens", SpireAgentConfig.maxTokens());
        payload.add("messages", messages);

        HttpURLConnection connection = (HttpURLConnection) new URL(SpireAgentConfig.chatEndpoint()).openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(SpireAgentConfig.timeoutMs());
        connection.setReadTimeout(SpireAgentConfig.timeoutMs());
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        connection.setRequestProperty("Authorization", "Bearer " + apiKey);

        byte[] requestBody = gson.toJson(payload).getBytes(StandardCharsets.UTF_8);
        try (OutputStream outputStream = connection.getOutputStream()) {
            outputStream.write(requestBody);
        }

        int status = connection.getResponseCode();
        boolean ok = status >= 200 && status < 300;
        InputStream stream = ok ? connection.getInputStream() : connection.getErrorStream();
        String responseBody = readAll(stream);

        if (!ok) {
            throw new IOException("API request failed with HTTP " + status + ": " + responseBody);
        }

        JsonObject root = new JsonParser().parse(responseBody).getAsJsonObject();
        JsonArray choices = root.getAsJsonArray("choices");
        if (choices == null || choices.size() == 0) {
            throw new IOException("API response has no choices: " + responseBody);
        }

        JsonObject firstChoice = choices.get(0).getAsJsonObject();
        JsonObject message = firstChoice.getAsJsonObject("message");
        if (message == null || !message.has("content")) {
            throw new IOException("API response missing message.content: " + responseBody);
        }
        return message.get("content").getAsString().trim();
    }

    private String normalizeRole(String role) {
        if ("assistant".equalsIgnoreCase(role) || "system".equalsIgnoreCase(role)) {
            return role.toLowerCase();
        }
        return "user";
    }

    private JsonObject message(String role, String content) {
        JsonObject message = new JsonObject();
        message.addProperty("role", role);
        message.addProperty("content", content);
        return message;
    }

    private String readAll(InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        try (InputStream input = stream; ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) != -1) {
                baos.write(buffer, 0, read);
            }
            return new String(baos.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    public static final class ChatTurn {
        public final String role;
        public final String content;

        public ChatTurn(String role, String content) {
            this.role = role;
            this.content = content;
        }
    }
}
