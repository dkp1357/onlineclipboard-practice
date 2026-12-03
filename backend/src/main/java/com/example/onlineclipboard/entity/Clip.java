package com.example.onlineclipboard.entity;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "clips")
public class Clip {

    @Id
    private UUID id;

    @Column(nullable = false, length = 4)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 4)
    private ClipKind kind;

    // TODO: why?
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "text_content", columnDefinition = "text")
    private String textContent;

    @Column(name = "file_name", length = 255)
    private String fileName;

    @Column(name = "content_type", length = 127)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "password_hash", length = 60)
    private String passwordHash;

    @Column(name = "burn_after_read", nullable = false)
    private boolean burnAfterRead;

    @Column(name = "owner_token_hash", nullable = false, length = 64)
    private String ownerTokenHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ClipStatus status;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false, insertable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "consumed_at")
    private Instant consumedAt;

    @Column(name = "purged_at")
    private Instant purgedAt;

    protected Clip() {
    }

    public Clip(UUID id, String code, ClipKind kind, String textContent, String fileName,
                String contentType, long sizeBytes, String passwordHash, boolean burnAfterRead,
                String ownerTokenHash) {
        this.id = id;
        this.code = code;
        this.kind = kind;
        this.textContent = textContent;
        this.fileName = fileName;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.passwordHash = passwordHash;
        this.burnAfterRead = burnAfterRead;
        this.ownerTokenHash = ownerTokenHash;
        this.status = ClipStatus.ACTIVE;
    }

    public UUID getId() {
        return this.id;
    }

    public String getCode() {
        return this.code;
    }

    public ClipKind getKind() {
        return this.kind;
    }

    public String getTextContent() {
        return this.textContent;
    }

    public String getFileName() {
        return this.fileName;
    }

    public String getContentType() {
        return this.contentType;
    }

    public long getSizeBytes() {
        return this.sizeBytes;
    }

    public String getPasswordHash() {
        return this.passwordHash;
    }

    public boolean isBurnAfterRead() {
        return this.burnAfterRead;
    }

    public String getOwnerTokenHash() {
        return this.ownerTokenHash;
    }

    public ClipStatus getStatus() {
        return this.status;
    }

    public Instant getCreatedAt() {
        return this.createdAt;
    }

    public Instant getExpiresAt() {
        return this.expiresAt;
    }

    public Instant getConsumedAt() {
        return this.consumedAt;
    }

    public Instant getPurgedAt() {
        return this.purgedAt;
    }
}
