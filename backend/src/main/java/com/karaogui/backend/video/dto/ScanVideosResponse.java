package com.karaogui.backend.video.dto;

import java.util.List;

/** Relative paths (under the video root) of files on disk that are not yet in the library. */
public record ScanVideosResponse(List<String> newVideos) {}
