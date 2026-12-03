package com.example.onlineclipboard;

import com.redis.testcontainers.RedisContainer;
import org.ministack.testcontainers.MiniStackContainer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
class TestcontainersConfiguration {

    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:19-alpine"));

    static final RedisContainer REDIS = new RedisContainer("redis:8.12-alpine");

    static final MiniStackContainer MINISTACK = new MiniStackContainer(DockerImageName.parse("ministackorg/ministack"));

    static {
        POSTGRES.start();
        REDIS.start();
        MINISTACK.start();

        // for local testing
        System.setProperty("app.s3.endpoint", MINISTACK.getEndpoint());
        System.setProperty("app.s3.region", "us-east-1");
        System.setProperty("app.s3.bucket", "clips-test");
        System.setProperty("app.s3.access-key", "test");
        System.setProperty("app.s3.secret-key", "test");
        System.setProperty("app.s3.path-style", "true");
        System.setProperty("app.s3.create-bucket", "true");
    }

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return POSTGRES;
    }

    @Bean
    @ServiceConnection
    RedisContainer redisContainer() {
        return REDIS;
    }

    @Bean
    MiniStackContainer ministackContainer() {
        return MINISTACK;
    }
}
