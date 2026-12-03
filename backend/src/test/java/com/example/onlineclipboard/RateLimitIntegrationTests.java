package com.example.onlineclipboard;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@Import(TestcontainersConfiguration.class)
class RateLimitIntegrationTests {

    @LocalServerPort
    int port;

    @Autowired
    TestRestTemplate rest;

    @Autowired
    StringRedisTemplate redis;

    private String clientIp;

    @BeforeEach
    void setUp() {
        // Apache HttpClient auto-retries 429 and honours Retry-After; tests must not hang.
        this.rest.getRestTemplate().setRequestFactory(new JdkClientHttpRequestFactory());
        Set<String> keys = this.redis.keys("rl:*");
        if (keys != null && !keys.isEmpty()) {
            this.redis.delete(keys);
        }
        this.clientIp = "203.0.113." + ThreadLocalRandom.current().nextInt(1, 250);
    }

    @Test
    void forgedLeftHandForwardedForCannotBypassTheFailedLookupLimit() {
        for (int i = 1; i <= 11; i++) {
            ResponseEntity<String> response = meta("9999", "10.1.0." + i + ", " + this.clientIp);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        }

        ResponseEntity<String> blocked = meta("9999", "10.9.9.9, " + this.clientIp);
        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(blocked.getHeaders().getFirst("Retry-After")).isNotBlank();
    }

    @Test
    void invalidCodeShapeIsRejectedBeforeLookup() {
        ResponseEntity<String> response = meta("abcd", this.clientIp);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private ResponseEntity<String> meta(String code, String forwardedFor) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Forwarded-For", forwardedFor);
        return this.rest.exchange(URI.create("http://localhost:" + this.port
                        + "/api/clips/" + code + "/meta"),
                HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }
}
