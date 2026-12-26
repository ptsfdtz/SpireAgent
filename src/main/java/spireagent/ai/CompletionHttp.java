package spireagent.ai;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Errors from this boundary are displayed in the UI and written to the log. */
final class CompletionHttp {
    static final int MAX_RESPONSE_BYTES = 1024 * 1024;
    private static final TypeAdapter<JsonElement> JSON = new Gson().getAdapter(JsonElement.class);

    private CompletionHttp() {
    }

    static String send(String endpoint, int timeout, String apiKey, byte[] body) throws IOException {
        HttpURLConnection connection;
        try {
            URL url = new URL(endpoint);
            if (!"http".equals(url.getProtocol()) && !"https".equals(url.getProtocol())) {
                throw new IOException();
            }
            connection = (HttpURLConnection) url.openConnection();
        } catch (IOException | RuntimeException ignored) {
            throw new IOException("Cannot open API endpoint. Check the configured URL.");
        }
        return send(connection, timeout, apiKey, body);
    }

    static String send(HttpURLConnection connection, int timeout, String apiKey, byte[] body) throws IOException {
        int status;
        byte[] response = null;
        try {
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(timeout);
            connection.setReadTimeout(timeout);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setRequestProperty("Authorization", "Bearer " + apiKey);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(body);
            }
            status = connection.getResponseCode();
            if (status >= 200 && status < 300 && connection.getContentLengthLong() <= MAX_RESPONSE_BYTES) {
                try (InputStream input = connection.getInputStream()) {
                    response = readBounded(input);
                }
            }
        } catch (SocketTimeoutException ignored) {
            throw new IOException("API request timed out.");
        } catch (IOException | RuntimeException ignored) {
            // Network exception messages can contain the endpoint or a server-provided body.
            throw new IOException("API request failed. Check the connection and endpoint.");
        } finally {
            connection.disconnect();
        }
        if (status < 200 || status >= 300) {
            throw new IOException("API request failed with HTTP " + status + ".");
        }
        if (response == null) {
            throw new IOException("API response exceeds the 1 MiB limit.");
        }
        return content(response);
    }

    private static byte[] readBounded(InputStream input) throws IOException {
        if (input == null) return new byte[0];
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int read;
        while ((read = input.read(buffer)) != -1) {
            if (read > MAX_RESPONSE_BYTES - bytes.size()) return null;
            bytes.write(buffer, 0, read);
        }
        return bytes.toByteArray();
    }

    private static String content(byte[] response) throws IOException {
        JsonElement root;
        try (JsonReader reader = new JsonReader(new InputStreamReader(
                new ByteArrayInputStream(response), StandardCharsets.UTF_8.newDecoder()))) {
            root = JSON.read(reader);
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new IOException();
        } catch (IOException | RuntimeException ignored) {
            throw new IOException("API response is not valid JSON.");
        }
        JsonElement choices = field(root, "choices");
        if (choices == null || !choices.isJsonArray() || choices.getAsJsonArray().size() == 0) {
            throw new IOException("API response has no choices.");
        }
        JsonElement message = field(choices.getAsJsonArray().get(0), "message");
        JsonElement content = field(message, "content");
        String text = string(content);
        if (content != null && content.isJsonArray()) {
            StringBuilder parts = new StringBuilder();
            for (JsonElement part : content.getAsJsonArray()) {
                if (!"text".equals(string(field(part, "type")))) continue;
                String value = string(field(part, "text"));
                if (value.isEmpty()) continue;
                if (parts.length() > 0) parts.append('\n');
                parts.append(value);
            }
            text = parts.toString();
        }
        if (text.isEmpty()) throw new IOException("API response has no usable message.content.");
        return text;
    }

    private static JsonElement field(JsonElement parent, String key) {
        return parent != null && parent.isJsonObject() ? parent.getAsJsonObject().get(key) : null;
    }

    private static String string(JsonElement value) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) return "";
        String text = value.getAsString().trim();
        return text.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c)) ? "" : text;
    }
}
