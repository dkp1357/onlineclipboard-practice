package com.example.onlineclipboard.dto;

import com.example.onlineclipboard.entity.ClipKind;

import java.time.Instant;
import java.util.UUID;

public class Dto {
    public record AccessRequest(String password) {
    }

    public record ClipAccessResponse(
            String kind,
            String text
    ) {
    }

    public record ClipContent(
            ClipKind kind,
            String textContent,
            String fileName,
            String contentType,
            long sizeBytes
    ) {
    }

    public record ClipCreatedResponse(
            String code,
            Instant expiresAt,
            String ownerToken,
            boolean passwordProtected,
            boolean burnAfterRead
    ) {
    }

    public record ClipMetaResponse(
            ClipKind kind,
            long sizeBytes,
            String fileName,
            boolean requiresPassword,
            boolean burnAfterRead,
            Instant expiresAt
    ) {
    }

    // TODO: check later
    public record PurgeRow(UUID id, ClipKind kind) {
    }
}
