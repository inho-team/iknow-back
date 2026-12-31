CREATE TABLE example_note (
    id BIGINT PRIMARY KEY,
    topic VARCHAR(255) NOT NULL
);
CREATE INDEX example_note_topic_id ON example_note (topic, id);

CREATE TABLE workflow_token (
    token_hash VARCHAR(64) PRIMARY KEY,
    owner_id VARCHAR(128) NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE TABLE workflow_item (
    id VARCHAR(36) PRIMARY KEY,
    owner_id VARCHAR(128) NOT NULL,
    kind VARCHAR(12) NOT NULL CHECK (kind IN ('note','job')),
    request_key VARCHAR(128) NOT NULL,
    original_value VARCHAR(255) NOT NULL,
    current_value VARCHAR(255) NOT NULL,
    revision BIGINT NOT NULL DEFAULT 1,
    UNIQUE (owner_id, kind, request_key)
);
