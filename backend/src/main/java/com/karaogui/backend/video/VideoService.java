package com.karaogui.backend.video;

import com.karaogui.backend.auth.GameScopeException;
import com.karaogui.backend.auth.PlayerIdentity;
import com.karaogui.backend.auth.ScopeGuard;
import com.karaogui.backend.config.KaraoguiProperties;
import com.karaogui.backend.error.GameStateException;
import com.karaogui.backend.performance.YoutubeMetadataClient;
import com.karaogui.backend.player.Player;
import com.karaogui.backend.player.PlayerRepository;
import com.karaogui.backend.video.dto.ImportVideoRequest;
import com.karaogui.backend.video.dto.RegisterLocalVideoRequest;
import com.karaogui.backend.video.dto.VideoDto;
import com.karaogui.backend.video.dto.VideoSearchResponse;
import com.karaogui.backend.video.storage.VideoStorage;
import jakarta.persistence.EntityNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class VideoService {

    static final int PAGE_SIZE = 6;
    static final int MAX_PAGE = 500;

    private final VideoRepository videoRepo;
    private final PlayerRepository playerRepo;
    private final YoutubeMetadataClient youtubeClient;
    private final VideoStorage videoStorage;
    private final KaraoguiProperties props;
    private final Clock clock;

    public VideoService(VideoRepository videoRepo, PlayerRepository playerRepo,
            YoutubeMetadataClient youtubeClient, VideoStorage videoStorage,
            KaraoguiProperties props, Clock clock) {
        this.videoRepo = videoRepo;
        this.playerRepo = playerRepo;
        this.youtubeClient = youtubeClient;
        this.videoStorage = videoStorage;
        this.props = props;
        this.clock = clock;
    }

    @Transactional
    public VideoDto importVideo(PlayerIdentity identity, ImportVideoRequest req) {
        ScopeGuard.requirePlayerScope(identity, identity.gameId());
        if (!isYoutubeEnabled()) {
            throw new GameStateException("YOUTUBE_DISABLED", "YouTube video import is currently disabled.");
        }
        String url = req.youtubeUrl() != null ? req.youtubeUrl().trim() : "";
        String youtubeId = YoutubeMetadataClient.extractId(url);
        if (youtubeId == null) {
            throw new GameStateException("NOT_A_YOUTUBE_VIDEO",
                    "This YouTube link can't be used. Please check the video and try another.");
        }

        String songTitle = blankToNull(req.songTitle());
        String artist = blankToNull(req.artist());

        // Idempotent import: an already-imported video is reused; only fill in newly-provided metadata.
        var existing = videoRepo.findByYoutubeId(youtubeId);
        if (existing.isPresent()) {
            Video video = existing.get();
            if (songTitle != null) {
                video.setSongTitle(songTitle);
            }
            if (artist != null) {
                video.setArtist(artist);
            }
            return toDto(videoRepo.save(video));
        }

        YoutubeMetadataClient.LookupResult metadata = youtubeClient.fetch(url);
        if (metadata.isRejected()) {
            throw new GameStateException(metadata.rejectReason(),
                    "This YouTube link can't be used. Please check the video and try another.");
        }

        String videoName = null;
        String thumbnailUrl = null;
        Long durationSeconds = null;
        if (metadata.metadata() != null) {
            videoName = blankToNull(metadata.metadata().title());
            thumbnailUrl = blankToNull(metadata.metadata().thumbnailUrl());
            durationSeconds = metadata.metadata().durationSeconds();
        }

        Video video = new Video(UUID.randomUUID(), youtubeId, url, videoName, thumbnailUrl,
                songTitle, artist, durationSeconds, clock.instant(), identity.playerId());
        return toDto(videoRepo.save(video));
    }

    @Transactional
    public VideoDto registerLocalVideo(RegisterLocalVideoRequest req) {
        String localPath;
        try {
            localPath = videoStorage.normalizeToRelativePath(req.videoUrl());
        } catch (IllegalArgumentException e) {
            throw new GameStateException("INVALID_VIDEO_PATH", e.getMessage());
        }

        String songTitle = blankToNull(req.songTitle());
        String artist = blankToNull(req.artist());
        String videoName = blankToNull(req.videoName());
        Long durationSeconds = req.durationSeconds();

        if (req.videoId() != null) {
            Video existing = videoRepo.findById(req.videoId())
                    .orElseThrow(() -> new EntityNotFoundException("Video not found: " + req.videoId()));
            existing.setLocalPath(localPath);
            applyOptionalMetadata(existing, videoName, songTitle, artist, durationSeconds);
            return toDto(videoRepo.save(existing));
        }

        String youtubeUrl = blankToNull(req.youtubeUrl());
        String youtubeId = null;
        if (youtubeUrl != null) {
            youtubeId = YoutubeMetadataClient.extractId(youtubeUrl);
            if (youtubeId == null) {
                throw new GameStateException("NOT_A_YOUTUBE_VIDEO",
                        "This YouTube link can't be used. Please check the video and try another.");
            }
        }

        var byPath = videoRepo.findByLocalPath(localPath);
        if (byPath.isPresent()) {
            Video existing = byPath.get();
            applyOptionalMetadata(existing, videoName, songTitle, artist, durationSeconds);
            return toDto(videoRepo.save(existing));
        }

        if (youtubeId != null) {
            var byYoutube = videoRepo.findByYoutubeId(youtubeId);
            if (byYoutube.isPresent()) {
                Video existing = byYoutube.get();
                existing.setLocalPath(localPath);
                applyOptionalMetadata(existing, videoName, songTitle, artist, durationSeconds);
                return toDto(videoRepo.save(existing));
            }
        }

        String resolvedName = videoName != null ? videoName : defaultNameFromPath(localPath);
        Video video = new Video(UUID.randomUUID(), youtubeId, youtubeUrl, localPath, resolvedName,
                null, songTitle, artist, durationSeconds, clock.instant(), null);
        return toDto(videoRepo.save(video));
    }

    /**
     * Stores an uploaded video file under the configured video root and registers it in the
     * library. The on-disk file is named {@code <artist>_<song>_<duration>_<language>.<ext>}
     * (the original upload name is discarded); the extension is taken from the uploaded file.
     * Returns 409 ({@link GameStateException}) if a file with that name already exists.
     */
    @Transactional
    public VideoDto uploadLocalVideo(MultipartFile file, String artist, String song,
            String duration, String language) {
        if (file == null || file.isEmpty()) {
            throw new GameStateException("VIDEO_FILE_MISSING", "A video file is required.");
        }
        String artistValue = blankToNull(artist);
        String songValue = blankToNull(song);
        String durationValue = blankToNull(duration);
        String languageValue = blankToNull(language);
        if (artistValue == null || songValue == null || durationValue == null || languageValue == null) {
            throw new GameStateException("MISSING_FIELDS",
                    "Artist, song, duration and language are all required.");
        }

        String extension = extensionOf(file.getOriginalFilename());
        String filename = sanitizeSegment(artistValue) + "_" + sanitizeSegment(songValue) + "_"
                + sanitizeSegment(durationValue) + "_" + sanitizeSegment(languageValue) + "." + extension;

        String localPath;
        try (InputStream content = file.getInputStream()) {
            localPath = videoStorage.store(filename, content);
        } catch (FileAlreadyExistsException e) {
            throw new GameStateException("VIDEO_FILE_EXISTS",
                    "A file named \"" + filename + "\" already exists.");
        } catch (IllegalArgumentException e) {
            throw new GameStateException("INVALID_VIDEO_PATH", e.getMessage());
        } catch (IOException e) {
            throw new GameStateException("VIDEO_UPLOAD_FAILED", "Could not store the uploaded file.");
        }

        // Reuse the local-registration path to create the library row for the freshly-stored file.
        return registerLocalVideo(new RegisterLocalVideoRequest(
                null, localPath, songValue, artistValue, null,
                parseDurationSeconds(durationValue), null));
    }

    /**
     * Scans the video root for files that have no corresponding library row yet, returning their
     * paths (relative to the root) so the host can register metadata for each one.
     */
    @Transactional(readOnly = true)
    public List<String> scanForNewVideos() {
        List<String> onDisk;
        try {
            onDisk = videoStorage.listRelativeFilePaths();
        } catch (IOException e) {
            throw new GameStateException("VIDEO_SCAN_FAILED", "Could not scan the video folder.");
        }
        Set<String> known = Set.copyOf(videoRepo.findAllLocalPaths());
        return onDisk.stream().filter(path -> !known.contains(path)).toList();
    }

    @Transactional(readOnly = true)
    public VideoSearchResponse search(PlayerIdentity identity, String query, int page) {
        ScopeGuard.requireScope(identity, identity.gameId());
        int safePage = Math.clamp(page, 0, MAX_PAGE);
        // Fetch one extra row to determine hasMore without a separate count query.
        PageRequest req = PageRequest.of(0, safePage * PAGE_SIZE + PAGE_SIZE + 1);
        String q = query != null ? query.trim() : "";
        List<Video> rows;
        if (isYoutubeEnabled()) {
            rows = q.isEmpty()
                    ? videoRepo.findAllByOrderByCreatedAtDesc(req)
                    : videoRepo.search(q, req);
        } else {
            rows = q.isEmpty()
                    ? videoRepo.findAllLocalByOrderByCreatedAtDesc(req)
                    : videoRepo.searchLocal(q, req);
        }

        int from = safePage * PAGE_SIZE;
        if (from >= rows.size()) {
            return new VideoSearchResponse(List.of(), false);
        }
        int to = Math.min(from + PAGE_SIZE, rows.size());
        boolean hasMore = rows.size() > to;
        List<VideoDto> content = rows.subList(from, to).stream().map(this::toDto).toList();
        return new VideoSearchResponse(content, hasMore);
    }

    @Transactional
    public void deleteVideo(PlayerIdentity identity, UUID videoId) {
        ScopeGuard.requirePlayerScope(identity, identity.gameId());
        if (!isVideoDeleteEnabled()) {
            throw new GameStateException("VIDEO_DELETE_DISABLED", "Deleting videos is currently disabled.");
        }
        Player player = playerRepo.findByIdAndGameId(identity.playerId(), identity.gameId())
                .orElseThrow(() -> new GameScopeException("FORBIDDEN", "Player not found in this game."));
        if (!player.isHost()) {
            throw new GameScopeException("FORBIDDEN", "Only the host can remove videos from the library.");
        }
        Video video = videoRepo.findById(videoId)
                .orElseThrow(() -> new EntityNotFoundException("Video not found: " + videoId));
        videoRepo.delete(video);
    }

    private boolean isYoutubeEnabled() {
        return props.features() != null && props.features().youtube();
    }

    private boolean isVideoDeleteEnabled() {
        return props.features() != null && props.features().videoDelete();
    }

    private VideoDto toDto(Video v) {
        boolean hasLocalFile = v.getLocalPath() != null && !v.getLocalPath().isBlank();
        return new VideoDto(v.getId(), v.getYoutubeUrl(), hasLocalFile, v.getVideoName(),
                v.getThumbnailUrl(), v.getSongTitle(), v.getArtist(), v.getDurationSeconds());
    }

    private static void applyOptionalMetadata(Video video, String videoName, String songTitle,
            String artist, Long durationSeconds) {
        if (videoName != null) {
            video.setVideoName(videoName);
        }
        if (songTitle != null) {
            video.setSongTitle(songTitle);
        }
        if (artist != null) {
            video.setArtist(artist);
        }
        if (durationSeconds != null) {
            video.setDurationSeconds(durationSeconds);
        }
    }

    private static String defaultNameFromPath(String localPath) {
        Path fileName = Path.of(localPath).getFileName();
        if (fileName == null) {
            return localPath;
        }
        String name = fileName.toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static String blankToNull(String s) {
        if (s == null) {
            return null;
        }
        String trimmed = s.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * Strips path separators and control characters so a user-supplied value is safe to embed as
     * part of a single filename segment. Other characters (spaces, colons, etc.) are preserved.
     */
    private static String sanitizeSegment(String raw) {
        return raw.trim().replaceAll("[\\\\/\\x00-\\x1F]", "").trim();
    }

    /** Extension of the uploaded file, lowercased and reduced to alphanumerics; defaults to mp4. */
    private static String extensionOf(String originalFilename) {
        if (originalFilename == null || originalFilename.isBlank()) {
            return "mp4";
        }
        String name = Path.of(originalFilename).getFileName().toString();
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1) {
            return "mp4";
        }
        String ext = name.substring(dot + 1).replaceAll("[^A-Za-z0-9]", "").toLowerCase();
        return ext.isEmpty() ? "mp4" : ext;
    }

    private static final Pattern MMSS = Pattern.compile("^(\\d+):([0-5]?\\d)$");

    /** Best-effort parse of a duration field into seconds; supports plain seconds and m:ss. */
    private static Long parseDurationSeconds(String raw) {
        String s = raw.trim();
        try {
            if (s.matches("\\d+")) {
                return Long.parseLong(s);
            }
            Matcher m = MMSS.matcher(s);
            if (m.matches()) {
                return Long.parseLong(m.group(1)) * 60 + Long.parseLong(m.group(2));
            }
        } catch (NumberFormatException ignored) {
            // Unparseable duration strings fall through to null.
        }
        return null;
    }
}
