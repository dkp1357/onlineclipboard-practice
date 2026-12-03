package com.example.onlineclipboard.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("app.rate-limit")
public record RateLimitProperties(
        int createCapacity,
        int createRefillPerMinute,
        int lookupCapacity,
        int lookupRefillPerMinute,
        int failedCapacity,
        int failedRefillPerMinute,
        Duration blockDuration,
        int globalCreateCapacity,
        int globalCreateRefillPerMinute,
        int activeClipsPerIp
) {
}

