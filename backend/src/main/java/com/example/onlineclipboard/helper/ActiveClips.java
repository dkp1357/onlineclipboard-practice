package com.example.onlineclipboard.helper;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Component
public class ActiveClips {

    private static final DefaultRedisScript<Long> REGISTER = new DefaultRedisScript<>("""
			local key = KEYS[1]
			local now = tonumber(ARGV[1])
			local limit = tonumber(ARGV[2])
			local member = ARGV[3]
			local score = tonumber(ARGV[4])
			local ttl = tonumber(ARGV[5])
			redis.call('ZREMRANGEBYSCORE', key, 0, now)
			if redis.call('ZCARD', key) >= limit then
			  return 0
			end
			redis.call('ZADD', key, score, member)
			redis.call('PEXPIRE', key, ttl)
			return 1
			""", Long.class);

    private final StringRedisTemplate redis;

    public ActiveClips(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public boolean tryRegister(String ip, UUID clipId, Instant expiresAt, int limit) {
        long now = System.currentTimeMillis();
        long score = expiresAt.toEpochMilli();
        long ttl = Math.max(60_000L, score - now + 60_000L);
        Long result = this.redis.execute(REGISTER, List.of(activeKey(ip)),
                Long.toString(now), Integer.toString(limit), clipId.toString(),
                Long.toString(score), Long.toString(ttl));
        if (result != null && result == 1L) {
            this.redis.opsForValue().set(ipKey(clipId), ip, Duration.ofMillis(ttl));
            return true;
        }
        return false;
    }

    public void remove(String ip, UUID clipId) {
        this.redis.opsForZSet().remove(activeKey(ip), clipId.toString());
        this.redis.delete(ipKey(clipId));
    }

    public void removeById(UUID clipId) {
        Optional<String> ip = Optional.ofNullable(this.redis.opsForValue().get(ipKey(clipId)));
        ip.ifPresent(value -> remove(value, clipId));
    }

    private String activeKey(String ip) {
        return "act:" + ip;
    }

    private String ipKey(UUID clipId) {
        return "clip:ip:" + clipId;
    }
}

