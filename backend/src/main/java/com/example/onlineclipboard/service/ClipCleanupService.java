package com.example.onlineclipboard.service;


import java.util.List;

import com.example.onlineclipboard.dto.Dto;
import com.example.onlineclipboard.entity.ClipKind;
import com.example.onlineclipboard.entity.ClipStatus;
import com.example.onlineclipboard.repository.ClipJdbc;
import com.example.onlineclipboard.repository.ClipRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.onlineclipboard.config.CleanupProperties;

@Service
public class ClipCleanupService {

    private static final Logger log = LoggerFactory.getLogger(ClipCleanupService.class);

    private final ClipRepository repository;
    private final ClipJdbc jdbc;
    private final S3Storage storage;
    private final CleanupProperties properties;

    public ClipCleanupService(ClipRepository repository, ClipJdbc jdbc, S3Storage storage,
                              CleanupProperties properties) {
        this.repository = repository;
        this.jdbc = jdbc;
        this.storage = storage;
        this.properties = properties;
    }

    @Transactional
    public void runOnce() {
        int expired = this.repository.expireAllStale(ClipStatus.ACTIVE, ClipStatus.EXPIRED);
        if (expired > 0) {
            log.debug("Expired {} clips", expired);
        }

        List<Dto.PurgeRow> batch = this.jdbc.findPurgeBatch(this.properties.batchSize());
        for (Dto.PurgeRow row : batch) {
            if (row.kind() == ClipKind.FILE) {
                this.storage.delete(row.id());
            }
            this.jdbc.markPurged(row.id());
        }

        int deleted = this.jdbc.hardDelete(this.properties.retentionDays());
        if (deleted > 0) {
            log.debug("Hard-deleted {} clips", deleted);
        }
    }
}

