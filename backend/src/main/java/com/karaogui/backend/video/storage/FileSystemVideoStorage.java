package com.karaogui.backend.video.storage;

import com.karaogui.backend.config.KaraoguiProperties;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

@Component
public class FileSystemVideoStorage implements VideoStorage {

    private final Path rootDir;

    public FileSystemVideoStorage(KaraoguiProperties props) {
        this.rootDir = props.videos().rootDir().toAbsolutePath().normalize();
    }

    @Override
    public String normalizeToRelativePath(String inputPath) {
        if (inputPath == null || inputPath.isBlank()) {
            throw new IllegalArgumentException("Video path must not be blank.");
        }
        String cleaned = stripFileScheme(inputPath.trim());
        Path resolved = resolveUnderRoot(cleaned);
        if (resolved == null) {
            throw new IllegalArgumentException("Video path must point to a file inside " + rootDir);
        }
        return rootDir.relativize(resolved).toString().replace('\\', '/');
    }

    @Override
    public Optional<Resource> resolve(String storedPath) {
        if (storedPath == null || storedPath.isBlank()) {
            return Optional.empty();
        }
        String cleaned = stripFileScheme(storedPath.trim());
        Path resolved = resolveUnderRoot(cleaned);
        if (resolved == null || !Files.isRegularFile(resolved) || !Files.isReadable(resolved)) {
            return Optional.empty();
        }
        return Optional.of(new FileSystemResource(resolved));
    }

    @Override
    public String store(String filename, InputStream content) throws IOException {
        if (filename == null || filename.isBlank()) {
            throw new IllegalArgumentException("Filename must not be blank.");
        }
        Path candidate;
        try {
            candidate = Path.of(filename);
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException("Filename is not a valid path segment: " + filename);
        }
        // Reject anything that is not a bare single-segment name (no directories / traversal).
        if (candidate.getNameCount() != 1 || candidate.isAbsolute()
                || !candidate.getFileName().toString().equals(filename)) {
            throw new IllegalArgumentException("Filename must be a single path segment: " + filename);
        }
        Files.createDirectories(rootDir);
        Path target = rootDir.resolve(filename).normalize();
        if (!target.startsWith(rootDir) || target.equals(rootDir)) {
            throw new IllegalArgumentException("Filename must resolve to a file inside " + rootDir);
        }
        // Files.copy without REPLACE_EXISTING throws FileAlreadyExistsException if the target
        // exists — an atomic duplicate guard with no check-then-write race.
        Files.copy(content, target);
        return rootDir.relativize(target).toString().replace('\\', '/');
    }

    @Override
    public List<String> listRelativeFilePaths() throws IOException {
        if (!Files.isDirectory(rootDir)) {
            return List.of();
        }
        try (Stream<Path> paths = Files.walk(rootDir)) {
            return paths
                    .filter(Files::isRegularFile)
                    .filter(p -> {
                        Path name = p.getFileName();
                        return name != null && !name.toString().startsWith(".");
                    })
                    .map(p -> rootDir.relativize(p).toString().replace('\\', '/'))
                    .filter(s -> !s.isBlank())
                    .sorted()
                    .toList();
        }
    }

    private Path resolveUnderRoot(String rawPath) {
        try {
            Path candidate = Path.of(rawPath);
            Path resolved;
            if (candidate.isAbsolute()) {
                Path normalized = candidate.normalize();
                if (normalized.startsWith(rootDir)) {
                    resolved = normalized;
                } else {
                    // Treat leading "/" as relative to the configured video root
                    // (e.g. "/Radiohead-Creep.mp4" -> "<rootDir>/Radiohead-Creep.mp4").
                    String stripped = rawPath.replaceFirst("^/+", "");
                    if (stripped.isEmpty()) {
                        return null;
                    }
                    resolved = rootDir.resolve(stripped).normalize();
                }
            } else {
                resolved = rootDir.resolve(candidate).normalize();
            }
            if (!resolved.startsWith(rootDir) || resolved.equals(rootDir)) {
                return null;
            }
            return resolved;
        } catch (InvalidPathException e) {
            return null;
        }
    }

    private static String stripFileScheme(String raw) {
        if (!raw.startsWith("file://")) {
            return raw;
        }
        try {
            String decoded = URI.create(raw).getPath();
            if (decoded != null && !decoded.isBlank()) {
                return decoded;
            }
        } catch (IllegalArgumentException ignored) {
            // Fall through when raw file:// string contains unescaped spaces.
        }
        return raw.substring("file://".length());
    }
}
