package spireagent;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

final class ConfigFile {
    private ConfigFile() {
    }

    static Properties read(Path path) throws IOException {
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(path)) {
            properties.load(input);
        } catch (NoSuchFileException missing) {
            return new Properties();
        } catch (IllegalArgumentException malformed) {
            throw new IOException("Invalid configuration file. Check property escapes before saving.");
        }
        return properties;
    }

    static void replace(Path path, Properties properties) throws IOException {
        Path directory = path.toAbsolutePath().getParent();
        Files.createDirectories(directory);
        Path staged = Files.createTempFile(directory, "config-", ".tmp");
        try {
            try (OutputStream output = Files.newOutputStream(staged)) {
                properties.store(output, "SpireAgent configuration");
            }
            try {
                Files.move(staged, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(staged, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(staged);
        }
    }
}
