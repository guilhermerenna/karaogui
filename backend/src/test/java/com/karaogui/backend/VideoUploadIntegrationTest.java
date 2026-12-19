package com.karaogui.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.karaogui.backend.video.Video;
import com.karaogui.backend.video.VideoRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.util.FileSystemUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class VideoUploadIntegrationTest {

    private static final Path VIDEO_ROOT;

    static {
        try {
            VIDEO_ROOT = Files.createTempDirectory("karaogui-video-upload-test-");
        } catch (IOException e) {
            throw new IllegalStateException("Could not create temp video directory", e);
        }
    }

    @DynamicPropertySource
    static void videoProps(DynamicPropertyRegistry registry) {
        registry.add("karaogui.videos.root-dir", () -> VIDEO_ROOT.toAbsolutePath().toString());
    }

    @AfterAll
    static void cleanup() throws IOException {
        FileSystemUtils.deleteRecursively(VIDEO_ROOT);
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    VideoRepository videoRepo;

    @Autowired
    ObjectMapper mapper;

    @Test
    void upload_storesFileUnderDerivedNameAndRegistersLibraryRow() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "whatever-original-name.mp4", "video/mp4", new byte[] {1, 2, 3, 4});

        mvc.perform(multipart("/api/videos/local/upload")
                .file(file)
                .param("artist", "Queen")
                .param("song", "Bohemian Rhapsody")
                .param("duration", "225")
                .param("language", "English"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.hasLocalFile").value(true))
                .andExpect(jsonPath("$.songTitle").value("Bohemian Rhapsody"))
                .andExpect(jsonPath("$.artist").value("Queen"))
                .andExpect(jsonPath("$.durationSeconds").value(225));

        // The original upload name is discarded in favor of the derived name.
        Path stored = VIDEO_ROOT.resolve("Queen_Bohemian Rhapsody_225_English.mp4");
        assertThat(Files.exists(stored)).isTrue();
        assertThat(Files.readAllBytes(stored)).containsExactly(1, 2, 3, 4);
        assertThat(videoRepo.findByLocalPath("Queen_Bohemian Rhapsody_225_English.mp4")).isPresent();
    }

    @Test
    void upload_returns409WhenFileWithSameNameAlreadyExists() throws Exception {
        MockMultipartFile first = new MockMultipartFile(
                "file", "a.mp4", "video/mp4", new byte[] {9});
        mvc.perform(multipart("/api/videos/local/upload")
                .file(first)
                .param("artist", "Oasis")
                .param("song", "Wonderwall")
                .param("duration", "258")
                .param("language", "English"))
                .andExpect(status().isCreated());

        // Same derived name -> conflict, even with different bytes / original filename.
        MockMultipartFile second = new MockMultipartFile(
                "file", "b.mp4", "video/mp4", new byte[] {8, 8});
        mvc.perform(multipart("/api/videos/local/upload")
                .file(second)
                .param("artist", "Oasis")
                .param("song", "Wonderwall")
                .param("duration", "258")
                .param("language", "English"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VIDEO_FILE_EXISTS"));
    }

    @Test
    void upload_rejectsMissingField() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "c.mp4", "video/mp4", new byte[] {1});
        mvc.perform(multipart("/api/videos/local/upload")
                .file(file)
                .param("artist", "")
                .param("song", "Song")
                .param("duration", "100")
                .param("language", "English"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("MISSING_FIELDS"));
    }

    @Test
    void scan_returnsOnlyFilesNotYetInLibrary() throws Exception {
        Path dir = VIDEO_ROOT.resolve("scan-test");
        Files.createDirectories(dir);
        Files.write(dir.resolve("known.mp4"), new byte[] {1});
        Files.write(dir.resolve("fresh.mp4"), new byte[] {2});

        // Register one of the two files directly, by its root-relative path.
        videoRepo.save(new Video(UUID.randomUUID(), null, null, "scan-test/known.mp4",
                "Known", null, "Known Song", "Known Artist", 100L, Instant.now(), null));

        MvcResult res = mvc.perform(get("/api/videos/local/scan"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode newVideos = mapper.readTree(res.getResponse().getContentAsString()).get("newVideos");
        List<String> paths = new ArrayList<>();
        newVideos.forEach(n -> paths.add(n.asText()));

        assertThat(paths).contains("scan-test/fresh.mp4");
        assertThat(paths).doesNotContain("scan-test/known.mp4");
    }
}
