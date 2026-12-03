package com.example.onlineclipboard.config;

import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.redis.lettuce.Bucket4jLettuce;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import org.springframework.boot.data.redis.autoconfigure.DataRedisConnectionDetails;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

import java.time.Duration;

@Configuration(proxyBeanMethods = false)
public class RateLimitConfig {

    @Bean(destroyMethod = "shutdown")
    RedisClient bucket4jRedisClient(DataRedisConnectionDetails connectionDetails) {
        DataRedisConnectionDetails.Standalone standalone = connectionDetails.getStandalone();
        if (standalone == null) {
            throw new IllegalStateException(
                    "Bucket4j rate limiting requires a standalone Redis connection");
        }
        RedisURI.Builder uri = RedisURI.builder()
                .withHost(standalone.getHost())
                .withPort(standalone.getPort())
                .withDatabase(standalone.getDatabase())
                .withSsl(connectionDetails.getSslBundle() != null);
        String username = connectionDetails.getUsername();
        String password = connectionDetails.getPassword();
        if (StringUtils.hasText(username)) {
            uri.withAuthentication(username, password);
        }
        else if (StringUtils.hasText(password)) {
            uri.withPassword(password);
        }
        return RedisClient.create(uri.build());
    }

    @Bean
    ProxyManager<byte[]> bucketProxyManager(RedisClient bucket4jRedisClient) {
        return Bucket4jLettuce.casBasedBuilder(bucket4jRedisClient)
                .expirationAfterWrite(ExpirationAfterWriteStrategy
                        .basedOnTimeForRefillingBucketUpToMax(Duration.ofMinutes(10)))
                .build();
    }
}
