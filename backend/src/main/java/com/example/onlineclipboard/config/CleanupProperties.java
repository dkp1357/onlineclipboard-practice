package com.example.onlineclipboard.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.cleanup")
public record CleanupProperties(long intervalMs, int batchSize, int retentionDays) {
}
