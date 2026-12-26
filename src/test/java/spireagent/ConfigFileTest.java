package spireagent;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.stream.Stream;

import static org.junit.Assert.*;

public class ConfigFileTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    private Path path() {
        return temporary.getRoot().toPath().resolve("settings").resolve("example.properties");
    }

    @Test public void createsAndUpdatesWithoutLosingOtherProperties() throws IOException {
        Path path = path();
        Properties first = ConfigFile.read(path);
        assertTrue(first.isEmpty());
        first.setProperty("custom", "测试值");
        first.setProperty("model", "one");
        ConfigFile.replace(path, first);
        Properties next = ConfigFile.read(path);
        next.setProperty("model", "two");
        ConfigFile.replace(path, next);
        assertEquals("测试值", ConfigFile.read(path).getProperty("custom"));
        assertEquals("two", ConfigFile.read(path).getProperty("model"));
    }

    @Test public void partialWriteLeavesOriginalUntouchedAndCleansStagingFile() throws IOException {
        Path path = path();
        Files.createDirectories(path.getParent());
        byte[] original = "model=old\n".getBytes(StandardCharsets.UTF_8);
        Files.write(path, original);
        Properties broken = new Properties() {
            @Override public void store(OutputStream out, String comment) throws IOException {
                out.write('x');
                throw new IOException("synthetic write failure");
            }
        };
        assertThrows(IOException.class, () -> ConfigFile.replace(path, broken));
        assertArrayEquals(original, Files.readAllBytes(path));
        try (Stream<Path> files = Files.list(path.getParent())) {
            assertEquals(1L, files.count());
        }
    }

    @Test public void malformedInputIsNotTreatedAsAnEmptyConfiguration() throws IOException {
        Path path = path();
        Files.createDirectories(path.getParent());
        byte[] malformed = "model=\\u12XX\n".getBytes(StandardCharsets.UTF_8);
        Files.write(path, malformed);
        assertThrows(IOException.class, () -> ConfigFile.read(path));
        assertArrayEquals(malformed, Files.readAllBytes(path));
    }
}
