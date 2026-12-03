package com.example.onlineclipboard.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ClipCleanupJob {

    private final ClipCleanupService cleanupService;

    public ClipCleanupJob(ClipCleanupService cleanupService) {
        this.cleanupService = cleanupService;
    }

    @Scheduled(fixedDelayString = "${app.cleanup.interval-ms:60000}")
    public void run() {
        this.cleanupService.runOnce();
    }
}
