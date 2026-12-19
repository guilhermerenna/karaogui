package com.karaogui.backend.video;

import com.karaogui.backend.auth.PlayerIdentity;
import com.karaogui.backend.video.dto.RegisterLocalVideoRequest;
import com.karaogui.backend.video.dto.ScanVideosResponse;
import com.karaogui.backend.video.dto.VideoDto;
import com.karaogui.backend.video.dto.VideoSearchResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/videos")
class VideoController {

    private final VideoService videoService;

    VideoController(VideoService videoService) {
        this.videoService = videoService;
    }

    @GetMapping
    VideoSearchResponse search(PlayerIdentity identity,
            @RequestParam(name = "q", required = false, defaultValue = "") String q,
            @RequestParam(name = "page", required = false, defaultValue = "0") int page) {
        return videoService.search(identity, q, page);
    }

    @PostMapping("/local")
    @ResponseStatus(HttpStatus.CREATED)
    VideoDto registerLocal(@RequestBody RegisterLocalVideoRequest req) {
        return videoService.registerLocalVideo(req);
    }

    @PostMapping(path = "/local/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    VideoDto uploadLocal(
            @RequestPart("file") MultipartFile file,
            @RequestParam("artist") String artist,
            @RequestParam("song") String song,
            @RequestParam("duration") String duration,
            @RequestParam("language") String language) {
        return videoService.uploadLocalVideo(file, artist, song, duration, language);
    }

    @GetMapping("/local/scan")
    ScanVideosResponse scanLocal() {
        return new ScanVideosResponse(videoService.scanForNewVideos());
    }
}
