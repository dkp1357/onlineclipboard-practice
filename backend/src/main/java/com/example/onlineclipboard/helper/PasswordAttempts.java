package com.example.onlineclipboard.helper;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class PasswordAttempts {

    public static final int MAX_ATTEMPTS = 5;

    private final StringRedisTemplate redis;
    private final Map<UUID, Window> local = new ConcurrentHashMap<>();

    public PasswordAttempts(StringRedisTemplate redis) {
        this.redis = redis;
    }

    private record Window(long count, Instant expiresAt) {
    }

    private String key(UUID clipId) {
        return "rl:pw:" + clipId;
    }

    public void clear(UUID clipId) {
        try {
            this.redis.delete(key(clipId));
        }
        catch (RuntimeException ignored) {
            // Local fallback still needs clearing.
        }
        this.local.remove(clipId);
    }

    public long count(UUID clipId) {
        try {
            String value = this.redis.opsForValue().get(key(clipId));
            return value == null ? 0 : Long.parseLong(value);
        }
        catch (RuntimeException ex) {
            Window window = this.local.get(clipId);
            if (window == null || window.expiresAt().isBefore(Instant.now())) {
                return 0;
            }
            return window.count();
        }
    }

    public long increment(UUID clipId, Duration remainingLifetime) {
        try {
            String key = key(clipId);
            Long count = this.redis.opsForValue().increment(key);
            if (count != null && count == 1) {
                this.redis.expire(key, remainingLifetime);
            }
            return count == null ? 1 : count;
        }
        catch (RuntimeException ex) {
            return this.local.compute(clipId, (ignored, window) -> {
                if (window == null || window.expiresAt().isBefore(Instant.now())) {
                    return new Window(1, Instant.now().plus(remainingLifetime));
                }
                return new Window(window.count() + 1, window.expiresAt());
            }).count();
        }
    }
}
