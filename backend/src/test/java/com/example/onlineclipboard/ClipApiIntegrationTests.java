package com.example.onlineclipboard;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.example.onlineclipboard.dto.Dto;
import com.example.onlineclipboard.repository.ClipJdbc;
import com.example.onlineclipboard.service.ClipCleanupService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;



import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "app.rate-limit.create-capacity=1000",
                "app.rate-limit.create-refill-per-minute=1000",
                "app.rate-limit.lookup-capacity=1000",
                "app.rate-limit.lookup-refill-per-minute=1000",
                "app.rate-limit.failed-capacity=1000",
                "app.rate-limit.failed-refill-per-minute=1000",
                "app.rate-limit.global-create-capacity=1000",
                "app.rate-limit.global-create-refill-per-minute=1000",
                "app.rate-limit.active-clips-per-ip=1000"
        })
@AutoConfigureTestRestTemplate
@Import(TestcontainersConfiguration.class)
class ClipApiIntegrationTests {

    @LocalServerPort
    int port;

    @Autowired
    TestRestTemplate rest;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ClipJdbc clipJdbc;

    @Autowired
    ClipCleanupService cleanupService;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    org.springframework.data.redis.core.StringRedisTemplate redis;

    @Test
    void createsReadsAndBurnsATextClip() {
        Dto.ClipCreatedResponse created = createText("hello world", 5, null, true);

        assertThat(created.code()).matches("\\d{4}");
        assertThat(created.expiresAt()).isAfter(Instant.now());
        assertThat(created.ownerToken()).hasSize(64);
        assertThat(created.passwordProtected()).isFalse();
        assertThat(created.burnAfterRead()).isTrue();

        ResponseEntity<Map> meta = this.rest.getForEntity(metaUrl(created.code()), Map.class);
        assertThat(meta.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(meta.getBody()).containsEntry("kind", "TEXT");
        assertThat(meta.getBody()).containsEntry("burn_after_read", true);

        ResponseEntity<Map> access = accessText(created.code(), null);
        assertThat(access.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(access.getBody()).containsEntry("text", "hello world");

        assertThat(accessText(created.code(), null).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(this.rest.getForEntity(metaUrl(created.code()), Map.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void streamsFileAndConsumesOnlyAfterDownload() {
        byte[] payload = "binary-ish content".getBytes();
        Dto.ClipCreatedResponse created = createFile(payload, "notes.txt", false);

        ResponseEntity<byte[]> first = accessFile(created.code(), null);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(first.getBody()).isEqualTo(payload);
        assertThat(first.getHeaders().getContentDisposition().isAttachment()).isTrue();
        assertThat(first.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION))
                .contains("notes.txt");

        ResponseEntity<byte[]> second = accessFile(created.code(), null);
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(second.getBody()).isEqualTo(payload);
    }

    @Test
    void wrongPasswordNeverConsumesTheClip() {
        Dto.ClipCreatedResponse created = createText("secret text", 5, "hunter2", true);

        ResponseEntity<Map> wrong = accessText(created.code(), "nope");
        assertThat(wrong.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(wrong.getBody()).containsEntry("attempts_remaining", 4);

        ResponseEntity<Map> right = accessText(created.code(), "hunter2");
        assertThat(right.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(right.getBody()).containsEntry("text", "secret text");

        assertThat(accessText(created.code(), "hunter2").getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void rejectsInvalidCreatePayloads() {
        assertThat(createTextStatus("", 5, null, false))
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(createTextStatus("x".repeat(65_537), 5, null, false))
                .isEqualTo(HttpStatus.CONTENT_TOO_LARGE);
        assertThat(createTextStatus("hello", 0, null, false))
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(createTextStatus("hello", 61, null, false))
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(createTextStatus("hello", 5, "p".repeat(73), false))
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private HttpStatus createTextStatus(String text, int ttlMinutes, String password,
                                        boolean burnAfterRead) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("text", text);
        body.add("ttl_minutes", Integer.toString(ttlMinutes));
        body.add("burn_after_read", Boolean.toString(burnAfterRead));
        if (password != null) {
            body.add("password", password);
        }
        return HttpStatus.valueOf(this.rest.postForEntity(url("/api/clips"),
                new HttpEntity<>(body, multipartHeaders()), String.class).getStatusCode().value());
    }

    @Test
    void deleteRequiresTheOwnerToken() {
        Dto.ClipCreatedResponse created = createText("delete me", 5, null, false);

        HttpHeaders wrongHeaders = new HttpHeaders();
        wrongHeaders.set("X-Owner-Token", "0".repeat(64));
        ResponseEntity<Void> wrong = this.rest.exchange(URI.create(url("/api/clips/" + created.code())),
                HttpMethod.DELETE, new HttpEntity<>(wrongHeaders), Void.class);
        assertThat(wrong.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Owner-Token", created.ownerToken());
        ResponseEntity<Void> deleted = this.rest.exchange(
                URI.create(url("/api/clips/" + created.code())),
                HttpMethod.DELETE, new HttpEntity<>(headers), Void.class);
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(accessText(created.code(), null).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void exactlyOneConcurrentReaderBurnsTheClip() throws Exception {
        Dto.ClipCreatedResponse created = createText("only once", 5, null, true);
        int readers = 50;

        ExecutorService pool = Executors.newFixedThreadPool(readers);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < readers; i++) {
            results.add(pool.submit((Callable<Integer>) () -> {
                start.await();
                return accessText(created.code(), null).getStatusCode().value();
            }));
        }
        start.countDown();

        int successes = 0;
        for (Future<Integer> result : results) {
            int status = result.get(30, TimeUnit.SECONDS);
            if (status == 200) {
                successes++;
            }
            else {
                assertThat(status).isIn(404, 429);
            }
        }
        pool.shutdownNow();

        assertThat(successes).isEqualTo(1);
        assertThat(this.jdbc.queryForObject(
                "select count(*) from clips where id = ? and status = 'CONSUMED'",
                Integer.class, clipIdOf(created.code()))).isEqualTo(1);
    }

    @Test
    void redisFlushDoesNotProduceDuplicateActiveCodes() {
        for (int i = 0; i < 5; i++) {
            createText("existing " + i, 5, null, false);
        }
        Set<String> codeKeys = this.redis.keys("clip:code:*");
        if (codeKeys != null && !codeKeys.isEmpty()) {
            this.redis.delete(codeKeys);
        }

        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 25; i++) {
            Dto.ClipCreatedResponse created = createText("clip " + i, 5, null, false);
            assertThat(seen.add(created.code())).isTrue();
        }

        Integer duplicates = this.jdbc.queryForObject("""
				select count(*) from (
				  select code from clips where status = 'ACTIVE'
				  group by code having count(*) > 1
				) dup
				""", Integer.class);
        assertThat(duplicates).isZero();
    }

    @Test
    void twoActiveClipsCannotShareACode() throws Exception {
        String code = "4242";
        Instant expiresAt = Instant.now().plus(Duration.ofMinutes(5));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            UUID id = UUID.randomUUID();
            results.add(pool.submit(() -> {
                start.await();
                try {
                    this.jdbc.update("""
							insert into clips (id, code, kind, text_content, size_bytes,
							                   owner_token_hash, status, created_at, expires_at)
							values (?, ?, 'TEXT', 'x', 1, ?, 'ACTIVE', now(), now() + interval '5 minutes')
							""", id, code, "0".repeat(64));
                    return true;
                }
                catch (RuntimeException ex) {
                    return false;
                }
            }));
        }
        start.countDown();

        int inserted = 0;
        for (Future<Boolean> result : results) {
            if (result.get(30, TimeUnit.SECONDS)) {
                inserted++;
            }
        }
        pool.shutdownNow();
        this.jdbc.update("delete from clips where code = ?", code);

        assertThat(inserted).isEqualTo(1);
    }

    @Test
    void cleanupIsIdempotent() {
        Dto.ClipCreatedResponse created = createText("burn me", 5, null, true);
        UUID clipId = clipIdOf(created.code());
        accessText(created.code(), null);

        this.jdbc.update("update clips set created_at = now() - interval '2 hours', "
                + "expires_at = now() - interval '1 hour' where id = ?", clipId);

        this.cleanupService.runOnce();
        this.cleanupService.runOnce();

        Map<String, Object> row = this.jdbc.queryForMap(
                "select status, text_content, purged_at from clips where id = ?", clipId);
        assertThat(row.get("status")).isEqualTo("CONSUMED");
        assertThat(row.get("text_content")).isNull();
        assertThat(row.get("purged_at")).isNotNull();
        assertThat(this.jdbc.queryForObject("select count(*) from clips where id = ?",
                Integer.class, clipId)).isEqualTo(1);
    }

    @Test
    void publishableMetaDoesNotConsume() {
        Dto.ClipCreatedResponse created = createText("peek", 5, null, true);
        for (int i = 0; i < 3; i++) {
            assertThat(this.rest.getForEntity(metaUrl(created.code()), Map.class).getStatusCode())
                    .isEqualTo(HttpStatus.OK);
        }
        assertThat(accessText(created.code(), null).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private Dto.ClipCreatedResponse createText(String text, int ttlMinutes, String password,
                                               boolean burnAfterRead) {
        ResponseEntity<Dto.ClipCreatedResponse> response =
                createTextRaw(text, ttlMinutes, password, burnAfterRead);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response.getBody();
    }

    private ResponseEntity<Dto.ClipCreatedResponse> createTextRaw(String text, int ttlMinutes,
                                                                  String password, boolean burnAfterRead) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("text", text);
        body.add("ttl_minutes", Integer.toString(ttlMinutes));
        body.add("burn_after_read", Boolean.toString(burnAfterRead));
        if (password != null) {
            body.add("password", password);
        }
        return this.rest.postForEntity(url("/api/clips"),
                new HttpEntity<>(body, multipartHeaders()), Dto.ClipCreatedResponse.class);
    }

    private Dto.ClipCreatedResponse createFile(byte[] content, String name, boolean burnAfterRead) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new ByteArrayResource(content) {
            @Override
            public String getFilename() {
                return name;
            }
        });
        body.add("ttl_minutes", "5");
        body.add("burn_after_read", Boolean.toString(burnAfterRead));
        ResponseEntity<Dto.ClipCreatedResponse> response = this.rest.postForEntity(url("/api/clips"),
                new HttpEntity<>(body, multipartHeaders()), Dto.ClipCreatedResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response.getBody();
    }

    private ResponseEntity<Map> accessText(String code, String password) {
        return this.rest.postForEntity(url("/api/clips/" + code + "/access"),
                jsonBody(password), Map.class);
    }

    private ResponseEntity<byte[]> accessFile(String code, String password) {
        return this.rest.postForEntity(url("/api/clips/" + code + "/access"),
                jsonBody(password), byte[].class);
    }

    private HttpEntity<Map<String, String>> jsonBody(String password) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return new HttpEntity<>(password == null ? Map.of() : Map.of("password", password), headers);
    }

    private HttpHeaders multipartHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        return headers;
    }

    private String metaUrl(String code) {
        return url("/api/clips/" + code + "/meta");
    }

    private String url(String path) {
        return "http://localhost:" + this.port + path;
    }

    private UUID clipIdOf(String code) {
        return this.jdbc.queryForObject("select id from clips where code = ?", UUID.class, code);
    }
}
