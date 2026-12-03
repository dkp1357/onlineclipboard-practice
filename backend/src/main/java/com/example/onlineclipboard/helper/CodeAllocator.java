package com.example.onlineclipboard.helper;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

@Component
public class CodeAllocator {
    private static final int MAX_ATTEMPTS = 10;
    private static final int CODE_POOL = 10_000;

    private final StringRedisTemplate redis;
    private final SecureRandom random;

    public CodeAllocator(StringRedisTemplate redis, SecureRandom random) {
        this.redis = redis;
        this.random = random;
    }

    private String key(String code) {
        return "clip:code:" + code;
    }

    public void cache(String code, UUID clipId, Duration ttl) {
        if (!ttl.isNegative() && !ttl.isZero()) {
            this.redis.opsForValue().set(key(code), clipId.toString(), ttl);
        }
    }

    public void release(String code) {
        this.redis.delete(key(code));
    }

    public Optional<UUID> findClipId(String code) {
        String value = this.redis.opsForValue().get(key(code));
        if (value == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(value));
        }
        catch (IllegalArgumentException ex) {
            this.redis.delete(key(code));
            return Optional.empty();
        }
    }

    public Optional<String> reserve(UUID clipId, Duration ttl) {
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            String code = String.format("%04d", this.random.nextInt(CODE_POOL));
            Boolean reserved = this.redis.opsForValue()
                    .setIfAbsent(key(code), clipId.toString(), ttl);
            if (Boolean.TRUE.equals(reserved)) {
                return Optional.of(code);
            }
        }
        return Optional.empty();
    }
}
