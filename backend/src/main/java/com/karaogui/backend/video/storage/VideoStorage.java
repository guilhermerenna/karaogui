package com.karaogui.backend.video.storage;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import org.springframework.core.io.Resource;

public interface VideoStorage {

    /**
     * Normalizes an incoming path or {@code file://} URL into a relative path within the configured
     * video root directory, rejecting empty paths or traversal attempts outside the root.
     *
     * @throws IllegalArgumentException if the input is blank, malformed, or escapes the video root
     */
    String normalizeToRelativePath(String inputPath);

    /**
     * Writes {@code content} as a brand-new file named {@code filename} directly under the video
     * root directory and returns the resulting relative path. The write fails rather than
     * overwriting when a file with that name already exists.
     *
     * @param filename a single path segment (no directory separators or traversal)
     * @return the stored path, relative to the video root
     * @throws java.nio.file.FileAlreadyExistsException if a file with that name already exists
     * @throws IllegalArgumentException if {@code filename} is blank or not a single path segment
     * @throws IOException if the file cannot be written
     */
    String store(String filename, InputStream content) throws IOException;

    /**
     * Resolves a stored relative path into a readable {@link Resource}, returning empty if the path
     * escapes the configured video root or the file does not exist / cannot be read.
     */
    Optional<Resource> resolve(String storedPath);

    /**
     * Lists every regular file under the configured video root (recursively), as paths relative to
     * the root using {@code /} separators. Hidden files (names starting with {@code .}) are skipped.
     * Returns an empty list when the root directory does not exist.
     */
    List<String> listRelativeFilePaths() throws IOException;
}
