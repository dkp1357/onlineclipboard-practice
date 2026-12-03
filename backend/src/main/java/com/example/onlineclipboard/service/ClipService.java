package com.example.onlineclipboard.service;

import com.example.onlineclipboard.config.ClipProperties;
import com.example.onlineclipboard.config.RateLimitProperties;
import com.example.onlineclipboard.dto.Dto;
import com.example.onlineclipboard.entity.Clip;
import com.example.onlineclipboard.entity.ClipKind;
import com.example.onlineclipboard.entity.ClipStatus;
import com.example.onlineclipboard.expection.ApiException;
import com.example.onlineclipboard.helper.*;
import com.example.onlineclipboard.repository.ClipJdbc;
import com.example.onlineclipboard.repository.ClipRepository;


import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ClipService {

    private static final int CODE_ATTEMPTS = 3;

    private final ClipRepository repository;
    private final ClipJdbc jdbc;
    private final CodeAllocator codeAllocator;
    private final S3Storage storage;
    private final OwnerTokens ownerTokens;
    private final PasswordEncoder passwordEncoder;
    private final PasswordAttempts passwordAttempts;
    private final ActiveClips activeClips;
    private final ClipProperties clipProperties;
    private final RateLimitProperties rateLimitProperties;

    public ClipService(ClipRepository repository, ClipJdbc jdbc, CodeAllocator codeAllocator,
                       S3Storage storage, OwnerTokens ownerTokens, PasswordEncoder passwordEncoder,
                       PasswordAttempts passwordAttempts, ActiveClips activeClips,
                       ClipProperties clipProperties, RateLimitProperties rateLimitProperties) {
        this.repository = repository;
        this.jdbc = jdbc;
        this.codeAllocator = codeAllocator;
        this.storage = storage;
        this.ownerTokens = ownerTokens;
        this.passwordEncoder = passwordEncoder;
        this.passwordAttempts = passwordAttempts;
        this.activeClips = activeClips;
        this.clipProperties = clipProperties;
        this.rateLimitProperties = rateLimitProperties;
    }

    public Dto.ClipCreatedResponse create(String text, MultipartFile file, int ttlMinutes,
                                          String password, boolean burnAfterRead, String clientIp) {
        validateCreate(text, file, ttlMinutes, password);
        boolean hasFile = file != null && !file.isEmpty();
        String normalizedPassword = StringUtils.hasText(password) ? password : null;
        String fileName = hasFile ? sanitizeFileName(file.getOriginalFilename()) : null;
        long size = hasFile ? file.getSize() : text.getBytes(StandardCharsets.UTF_8).length;

        UUID clipId = UUID.randomUUID();
        String ownerToken = this.ownerTokens.generate();
        String ownerHash = this.ownerTokens.hash(ownerToken);
        String passwordHash = normalizedPassword == null ? null
                : this.passwordEncoder.encode(normalizedPassword);

        boolean registered = this.activeClips.tryRegister(clientIp, clipId,
                Instant.now().plus(Duration.ofMinutes(ttlMinutes)),
                this.rateLimitProperties.activeClipsPerIp());
        if (!registered) {
            throw ApiException.tooManyRequests(60);
        }

        boolean uploaded = false;
        try {
            if (hasFile) {
                try (InputStream input = file.getInputStream()) {
                    this.storage.put(clipId, input, size, file.getContentType());
                }
                catch (IOException ex) {
                    throw ApiException.serviceUnavailable("Could not store the uploaded file");
                }
                uploaded = true;
            }

            for (int attempt = 0; attempt < CODE_ATTEMPTS; attempt++) {
                Optional<String> reserved = this.codeAllocator.reserve(clipId,
                        Duration.ofMinutes(ttlMinutes));
                if (reserved.isEmpty()) {
                    throw ApiException.serviceUnavailable("No access codes are currently available");
                }
                String code = reserved.get();
                try {
                    Clip clip = new Clip(clipId, code, hasFile ? ClipKind.FILE : ClipKind.TEXT,
                            hasFile ? null : text, fileName,
                            hasFile ? file.getContentType() : "text/plain",
                            size, passwordHash, burnAfterRead, ownerHash);
                    Instant expiresAt = this.jdbc.expireStaleHolderAndInsert(clip, ttlMinutes);
                    return new Dto.ClipCreatedResponse(code, expiresAt, ownerToken,
                            passwordHash != null, burnAfterRead);
                }
                catch (DataIntegrityViolationException ex) {
                    // Lost Redis state or a concurrent create won the code; retry.
                    safeRelease(code);
                }
            }
            throw ApiException.serviceUnavailable("No access codes are currently available");
        }
        catch (RuntimeException ex) {
            safeRemoveActive(clipId);
            if (uploaded) {
                this.storage.delete(clipId);
            }
            throw ex;
        }
    }

    public Dto.ClipMetaResponse metadata(String code) {
        Clip clip = resolveActive(code).orElseThrow(ApiException::notFound);
        return new Dto.ClipMetaResponse(clip.getKind(), clip.getSizeBytes(), clip.getFileName(),
                clip.getPasswordHash() != null, clip.isBurnAfterRead(), clip.getExpiresAt());
    }

    public AccessResult access(String code, String password) {
        Clip clip = resolveActive(code).orElseThrow(ApiException::notFound);
        if (clip.getPasswordHash() != null) {
            verifyPassword(clip, password);
        }

        if (clip.isBurnAfterRead()) {
            Dto.ClipContent content = this.jdbc.consume(clip.getId())
                    .orElseThrow(ApiException::notFound);
            safeRelease(code);
            safeRemoveActive(clip.getId());
            return new AccessResult(clip.getId(), content, true);
        }

        Dto.ClipContent content = new Dto.ClipContent(clip.getKind(), clip.getTextContent(),
                clip.getFileName(), clip.getContentType(), clip.getSizeBytes());
        return new AccessResult(clip.getId(), content, false);
    }

    @Transactional
    public void delete(String code, String ownerToken) {
        Clip clip = this.repository.findActiveByCode(code, ClipStatus.ACTIVE)
                .orElseThrow(ApiException::notFound);
        if (!this.ownerTokens.matches(ownerToken, clip.getOwnerTokenHash())) {
            throw ApiException.notFound();
        }
        int updated = this.repository.markDeleted(clip.getId(), ClipStatus.ACTIVE, ClipStatus.DELETED);
        if (updated == 0) {
            throw ApiException.notFound();
        }
        safeRelease(code);
        safeRemoveActive(clip.getId());
    }

    private Optional<Clip> resolveActive(String code) {
        try {
            Optional<UUID> cached = this.codeAllocator.findClipId(code);
            if (cached.isPresent()) {
                Optional<Clip> clip = this.repository.findActiveById(cached.get(), ClipStatus.ACTIVE);
                if (clip.isPresent()) {
                    return clip;
                }
                safeRelease(code);
            }
        }
        catch (RuntimeException ex) {
            // Redis is a cache here; Postgres is authoritative.
        }

        Optional<Clip> clip = this.repository.findActiveByCode(code, ClipStatus.ACTIVE);
        clip.ifPresent(found -> {
            Duration remaining = Duration.between(Instant.now(), found.getExpiresAt());
            try {
                this.codeAllocator.cache(code, found.getId(), remaining);
            }
            catch (RuntimeException ignored) {
                // Cache population is best-effort.
            }
        });
        return clip;
    }

    private void verifyPassword(Clip clip, String password) {
        long used = this.passwordAttempts.count(clip.getId());
        if (used >= PasswordAttempts.MAX_ATTEMPTS) {
            throw ApiException.forbidden("Too many password attempts")
                    .withProperty("attempts_remaining", 0);
        }
        if (password == null
                || !this.passwordEncoder.matches(password, clip.getPasswordHash())) {
            long attempts = this.passwordAttempts.increment(clip.getId(), remainingLifetime(clip));
            throw ApiException.forbidden("Wrong password")
                    .withProperty("attempts_remaining",
                            Math.max(0, PasswordAttempts.MAX_ATTEMPTS - attempts));
        }
        this.passwordAttempts.clear(clip.getId());
    }

    private Duration remainingLifetime(Clip clip) {
        Duration duration = Duration.between(Instant.now(), clip.getExpiresAt());
        return duration.isNegative() || duration.isZero() ? Duration.ofMinutes(1) : duration;
    }

    private void validateCreate(String text, MultipartFile file, int ttlMinutes, String password) {
        if (ttlMinutes < 1 || ttlMinutes > 60) {
            throw ApiException.badRequest("ttl_minutes must be between 1 and 60");
        }
        boolean hasText = text != null;
        boolean hasFile = file != null && !file.isEmpty();
        if (hasText == hasFile) {
            throw ApiException.badRequest("Provide exactly one of text or file");
        }
        if (hasText && text.getBytes(StandardCharsets.UTF_8).length > this.clipProperties.textMaxBytes()) {
            throw ApiException.payloadTooLarge("Text exceeds the "
                    + this.clipProperties.textMaxBytes() + "-byte limit");
        }
        if (hasText && text.isEmpty()) {
            throw ApiException.badRequest("Text must not be empty");
        }
        if (hasFile && file.getSize() > this.clipProperties.fileMaxBytes()) {
            throw ApiException.payloadTooLarge("File exceeds the "
                    + this.clipProperties.fileMaxBytes() + "-byte limit");
        }
        if (password != null && password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw ApiException.badRequest("Password must be at most 72 bytes");
        }
    }

    private String sanitizeFileName(String original) {
        if (original == null || original.isBlank()) {
            return "download";
        }
        String name = original.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        name = name.replaceAll("[\\p{Cntrl}]", "").trim();
        if (name.isEmpty() || name.equals(".") || name.equals("..")) {
            return "download";
        }
        return name.length() > 255 ? name.substring(0, 255) : name;
    }

    private void safeRelease(String code) {
        try {
            this.codeAllocator.release(code);
        }
        catch (RuntimeException ignored) {
            // Redis may be unavailable; the TTL and unique index are backstops.
        }
    }

    private void safeRemoveActive(UUID clipId) {
        try {
            this.activeClips.removeById(clipId);
        }
        catch (RuntimeException ignored) {
            // The sorted set is pruned by expiry.
        }
    }

    public record AccessResult(UUID clipId, Dto.ClipContent content, boolean burnAfterRead) {
    }
}
