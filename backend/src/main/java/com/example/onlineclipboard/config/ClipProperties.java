package com.example.onlineclipboard.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.clip")
public record ClipProperties(
        int textMaxBytes,
        int fileMaxBytes,
        int defaultTtlMinutes
) {
}