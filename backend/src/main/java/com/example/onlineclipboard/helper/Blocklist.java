package com.example.onlineclipboard.helper;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class Blocklist {

    private final StringRedisTemplate redis;
    private final Map<String, Instant> local = new ConcurrentHashMap<>();

    public Blocklist(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public boolean isBlocked(String ip) {
        try {
            return Boolean.TRUE.equals(this.redis.hasKey(key(ip)));
        }
        catch (RuntimeException ex) {
            Instant until = this.local.get(ip);
            if (until == null) {
                return false;
            }
            if (until.isAfter(Instant.now())) {
                return true;
            }
            this.local.remove(ip);
            return false;
        }
    }

    public void block(String ip, Duration duration) {
        try {
            this.redis.opsForValue().set(key(ip), "1", duration);
        }
        catch (RuntimeException ex) {
            this.local.put(ip, Instant.now().plus(duration));
        }
    }

    private String key(String ip) {
        return "rl:block:" + ip;
    }
}
