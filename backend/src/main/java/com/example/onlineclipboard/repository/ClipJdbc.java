package com.example.onlineclipboard.repository;

import com.example.onlineclipboard.dto.Dto;
import com.example.onlineclipboard.entity.Clip;
import com.example.onlineclipboard.entity.ClipKind;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class ClipJdbc {
    private final JdbcTemplate jdbcTemplate;

    public ClipJdbc(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void insert(Clip clip, int ttlMinutes) {
        this.jdbcTemplate.update("""
				insert into clips (id, code, kind, text_content, file_name, content_type,
				                   size_bytes, password_hash, burn_after_read, owner_token_hash,
				                   status, created_at, expires_at)
				values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'ACTIVE', now(),
				        now() + make_interval(mins => ?))
				""",
                clip.getId(),
                clip.getCode(),
                clip.getKind().name(),
                clip.getTextContent(),
                clip.getFileName(),
                clip.getContentType(),
                clip.getSizeBytes(),
                clip.getPasswordHash(),
                clip.isBurnAfterRead(),
                clip.getOwnerTokenHash(),
                ttlMinutes);
    }

    public Instant findExpiresAt(UUID id) {
        return this.jdbcTemplate.queryForObject(
                "select expires_at from clips where id = ?",
                (rs, rowNum) -> rs.getObject("expires_at", OffsetDateTime.class).toInstant(),
                id);
    }

    @Transactional
    public Instant expireStaleHolderAndInsert(Clip clip, int ttlMinutes) {
        this.jdbcTemplate.update("""
				update clips set status = 'EXPIRED'
				where code = ? and status = 'ACTIVE' and expires_at <= now()
				""", clip.getCode());
        insert(clip, ttlMinutes);
        return findExpiresAt(clip.getId());
    }

    public Optional<Dto.ClipContent> consume(UUID id) {
        List<Dto.ClipContent> rows = this.jdbcTemplate.query("""
				update clips
				set status = 'CONSUMED', consumed_at = now()
				where id = ? and status = 'ACTIVE' and expires_at > now()
				returning kind, text_content, file_name, content_type, size_bytes
				""",
                (rs, rowNum) -> new Dto.ClipContent(
                        ClipKind.valueOf(rs.getString("kind")),
                        rs.getString("text_content"),
                        rs.getString("file_name"),
                        rs.getString("content_type"),
                        rs.getLong("size_bytes")),
                id);
        return rows.stream().findFirst();
    }

    public List<Dto.PurgeRow> findPurgeBatch(int limit) {
        return this.jdbcTemplate.query("""
				select id, kind from clips
				where purged_at is null and status <> 'ACTIVE'
				order by id
				limit ?
				for update skip locked
				""",
                (rs, rowNum) -> new Dto.PurgeRow(
                        rs.getObject("id", UUID.class),
                        ClipKind.valueOf(rs.getString("kind"))),
                limit);
    }

    public void markPurged(UUID id) {
        this.jdbcTemplate.update("""
				update clips
				set text_content = null, purged_at = now()
				where id = ? and purged_at is null
				""", id);
    }

    public int hardDelete(int retentionDays) {
        return this.jdbcTemplate.update("""
				delete from clips
				where purged_at < now() - make_interval(days => ?)
				""", retentionDays);
    }
}
