package spireagent.ai;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.Assert.*;

public class CompletionHttpTest {
    private static final String MARKER = "private-fixture-content";
    private static final byte[] REQUEST = "{}".getBytes(StandardCharsets.UTF_8);

    private static String response(String content) {
        return "{\"choices\":[{\"message\":{\"content\":" + content + "}}]}";
    }

    private static class Fixture extends HttpURLConnection {
        final ByteArrayOutputStream request = new ByteArrayOutputStream();
        InputStream input;
        boolean read;
        boolean closed;
        boolean disconnected;
        long declared = -1;

        Fixture(int code, String text) {
            this(code, text.getBytes(StandardCharsets.UTF_8));
        }

        Fixture(int code, byte[] bytes) {
            super(null);
            responseCode = code;
            input = new ByteArrayInputStream(bytes) {
                @Override public void close() throws IOException {
                    closed = true;
                    super.close();
                }
            };
        }

        @Override public void connect() { fail("No network expected"); }
        @Override public boolean usingProxy() { return false; }
        @Override public void disconnect() { disconnected = true; }
        @Override public int getResponseCode() { return responseCode; }
        @Override public long getContentLengthLong() { return declared; }
        @Override public OutputStream getOutputStream() throws IOException { return request; }
        @Override public InputStream getInputStream() {
            read = true;
            return input;
        }
        @Override public InputStream getErrorStream() {
            throw new AssertionError("An HTTP error body must not be read");
        }
    }

    private static String send(Fixture fixture) throws IOException {
        return CompletionHttp.send(fixture, 3000, "synthetic", REQUEST);
    }

    private static IOException reject(Fixture fixture) {
        IOException error = assertThrows(IOException.class, () -> send(fixture));
        StringWriter trace = new StringWriter();
        error.printStackTrace(new PrintWriter(trace));
        assertFalse(trace.toString().contains(MARKER));
        assertTrue(fixture.disconnected);
        return error;
    }

    @Test public void readsUtf8AndReleasesConnection() throws Exception {
        Fixture f = new Fixture(200, response("\"  建议一\\n建议二  \""));
        assertEquals("建议一\n建议二", send(f));
        assertEquals("POST", f.getRequestMethod());
        assertEquals(3000, f.getReadTimeout());
        assertEquals(3000, f.getConnectTimeout());
        assertArrayEquals(REQUEST, f.request.toByteArray());
        assertTrue(f.closed);
        assertTrue(f.disconnected);
    }

    @Test public void collectsOnlyTextBlocks() throws Exception {
        Fixture f = new Fixture(200, response("[{\"type\":\"text\",\"text\":\"第一段\"},"
            + "{\"type\":\"other\",\"text\":\"" + MARKER + "\"},"
            + "{\"type\":\"text\",\"text\":\"第二段\"}]"));
        assertEquals("第一段\n第二段", send(f));
    }

    @Test public void doesNotReadOrLogErrorBodies() {
        for (int status : new int[] {400, 401, 429, 503}) {
            Fixture f = new Fixture(status, MARKER);
            assertTrue(reject(f).getMessage().contains("HTTP " + status));
            assertFalse(f.read);
        }
    }

    @Test public void rejectsMalformedOrMissingFieldsWithoutEchoingTheBody() {
        String[] invalid = {"", "not-json-" + MARKER, "null", "[]", "{\"choices\":null}",
            "{\"error\":\"" + MARKER + "\",\"choices\":[]}", "{\"choices\":[null]}",
            "{\"choices\":[{\"message\":\"" + MARKER + "\"}]}",
            "{\"choices\":[{\"message\":{\"refusal\":\"" + MARKER + "\"}}]}",
            response("\"example\"") + MARKER, response("null"), response("false"),
            response("123"), response("{}"), response("[]"), response("\" \\n\\t　\"")};
        for (String body : invalid) {
            Fixture f = new Fixture(200, body);
            reject(f);
            assertTrue(f.closed);
        }
    }

    @Test public void handlesMissingStreamAndInvalidUtf8() {
        Fixture noContent = new Fixture(204, "");
        noContent.input = null;
        reject(noContent);
        reject(new Fixture(200, new byte[] {(byte) 0xc3, 40}));
    }

    @Test public void boundsDeclaredAndStreamingBodies() throws IOException {
        Fixture declared = new Fixture(200, "");
        declared.declared = CompletionHttp.MAX_RESPONSE_BYTES + 1;
        assertTrue(reject(declared).getMessage().contains("limit"));
        assertFalse(declared.read);

        byte[] body = new byte[CompletionHttp.MAX_RESPONSE_BYTES];
        Arrays.fill(body, (byte) ' ');
        byte[] json = response("\"ok\"").getBytes(StandardCharsets.UTF_8);
        System.arraycopy(json, 0, body, 0, json.length);
        assertEquals("ok", send(new Fixture(200, body)));
        Fixture oversized = new Fixture(200, Arrays.copyOf(body, body.length + 1));
        assertTrue(reject(oversized).getMessage().contains("limit"));
        assertTrue(oversized.closed);
    }

    @Test public void sanitizesFailuresWhileWritingAndReading() {
        Fixture unavailable = new Fixture(200, "") {
            @Override public OutputStream getOutputStream() throws IOException {
                throw new IOException(MARKER);
            }
        };
        reject(unavailable);
        Fixture timeout = new Fixture(200, "");
        timeout.input = new InputStream() {
            @Override public int read() throws IOException { throw new SocketTimeoutException(MARKER); }
        };
        assertTrue(reject(timeout).getMessage().contains("timed out"));
    }

    @Test public void rejectsInvalidEndpointsBeforeConnecting() {
        IOException error = assertThrows(IOException.class, () ->
            CompletionHttp.send("invalid-" + MARKER, 3000, "synthetic", REQUEST));
        assertFalse(error.getMessage().contains(MARKER));
        assertNull(error.getCause());
    }
}
