CREATE TABLE clips (
                       id UUID PRIMARY KEY,
                       code VARCHAR(4) NOT NULL CHECK (code ~ '^[0-9]{4}$'),
    kind VARCHAR(4) NOT NULL CHECK (kind IN ('TEXT', 'FILE')),
    text_content TEXT,
    file_name VARCHAR(255),
    content_type VARCHAR(127),
    size_bytes BIGINT NOT NULL CHECK (size_bytes >= 0),
    password_hash VARCHAR(60),
    burn_after_read BOOLEAN NOT NULL DEFAULT FALSE,
    owner_token_hash VARCHAR(64) NOT NULL,
    status VARCHAR(10) NOT NULL DEFAULT 'ACTIVE' CHECK (
        status IN ('ACTIVE', 'EXPIRED', 'CONSUMED', 'DELETED')
    ),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    purged_at TIMESTAMPTZ,
    CONSTRAINT clips_expiry_after_creation CHECK (expires_at > created_at),
    CONSTRAINT clips_expiry_within_limit CHECK (expires_at <= created_at + interval '60 minutes'),
    CONSTRAINT clips_text_only_for_text CHECK (
        kind = 'TEXT'
        OR text_content IS NULL
    ),
    CONSTRAINT clips_file_only_for_file CHECK (
        kind = 'FILE'
        OR file_name IS NULL
    ),
    CONSTRAINT clips_active_text_has_content CHECK (
        status <> 'ACTIVE'
        OR kind <> 'TEXT'
        OR text_content IS NOT NULL
    )
);

CREATE UNIQUE INDEX uq_clips_active_code ON clips (code)
    WHERE
    status = 'ACTIVE';

CREATE INDEX idx_clips_expiry ON clips (expires_at)
    WHERE
    status = 'ACTIVE';

CREATE INDEX idx_clips_to_purge ON clips (id)
    WHERE
    purged_at IS NULL
    AND status <> 'ACTIVE';

CREATE INDEX idx_clips_purged_at ON clips (purged_at)
    WHERE
    purged_at IS NOT NULL;

COMMENT ON TABLE clips IS 'One-time clipboard entries. Postgres is the source of truth.';

COMMENT ON COLUMN clips.owner_token_hash IS 'SHA-256 hex of the one-time owner token.';

COMMENT ON COLUMN clips.purged_at IS 'Set when text is nulled / the S3 object is deleted.';