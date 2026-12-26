package spireagent.ai;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import spireagent.SpireAgentConfig;
import spireagent.model.GameSnapshot;

import java.io.IOException;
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

        byte[] requestBody = gson.toJson(payload).getBytes(StandardCharsets.UTF_8);
        return CompletionHttp.send(SpireAgentConfig.chatEndpoint(), SpireAgentConfig.timeoutMs(),
            apiKey, requestBody);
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

    public static final class ChatTurn {
        public final String role;
        public final String content;

        public ChatTurn(String role, String content) {
            this.role = role;
            this.content = content;
        }
    }
}
