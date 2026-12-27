CREATE TABLE notes (
    id               UUID         PRIMARY KEY,
    author           VARCHAR(255) NOT NULL,
    last_modified_by VARCHAR(255) NOT NULL,
    created_at       TIMESTAMPTZ  NOT NULL,
    updated_at       TIMESTAMPTZ  NOT NULL,
    content          JSONB        NOT NULL,
    version          BIGINT       NOT NULL DEFAULT 0
);

CREATE INDEX idx_notes_updated_at ON notes (updated_at DESC);
