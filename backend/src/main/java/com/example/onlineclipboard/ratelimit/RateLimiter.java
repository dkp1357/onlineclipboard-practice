package com.example.onlineclipboard.ratelimit;

import com.example.onlineclipboard.expection.ApiException;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);

    private final ProxyManager<byte[]> proxyManager;
    private final Map<String, Bucket> localBuckets = new ConcurrentHashMap<>();

    public RateLimiter(ProxyManager<byte[]> proxyManager) {
        this.proxyManager = proxyManager;
    }

    private Bandwidth limit(int capacity, int refillPerMinute) {
        return Bandwidth.builder()
                .capacity(capacity)
                .refillGreedy(refillPerMinute, Duration.ofMinutes(1))
                .build();
    }

    private BucketConfiguration configuration(int capacity, int refillPerMinute) {
        return BucketConfiguration.builder()
                .addLimit(limit(capacity, refillPerMinute))
                .build();
    }

    public ConsumptionProbe consume(String key, int capacity, int refillPerMinute,
                                    boolean allowLocalFallback) {
        try {
            Bucket bucket = this.proxyManager.getProxy(key.getBytes(StandardCharsets.UTF_8),
                    () -> configuration(capacity, refillPerMinute));
            return bucket.tryConsumeAndReturnRemaining(1);
        }
        catch (RuntimeException ex) {
            if (!allowLocalFallback) {
                log.warn("Distributed rate limiter unavailable for {}", key, ex);
                throw ApiException.serviceUnavailable("Rate limiter unavailable");
            }
            log.warn("Falling back to local rate limiter for {}", key);
            Bucket local = this.localBuckets.computeIfAbsent(key, ignored -> Bucket.builder()
                    .addLimit(limit(Math.max(1, capacity / 2), Math.max(1, refillPerMinute / 2)))
                    .build());
            return local.tryConsumeAndReturnRemaining(1);
        }
    }
}
