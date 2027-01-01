CREATE TABLE IF NOT EXISTS iknow_idempotency (
    scope_id VARCHAR(128) NOT NULL,
    operation_name VARCHAR(128) NOT NULL,
    request_key VARCHAR(128) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    result_ref VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (scope_id, operation_name, request_key)
);
