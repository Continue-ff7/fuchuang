package com.fuchang.task;

import com.fuchang.service.IMediaService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MediaCleanupTask {
    private final IMediaService media;

    @Scheduled(fixedDelayString = "${app.media-cleanup-ms}", initialDelayString = "${app.media-cleanup-ms}")
    public void clean() { media.cleanup(); }
}
