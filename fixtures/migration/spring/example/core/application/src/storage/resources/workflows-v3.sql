CREATE TABLE workflow_quota (
    bucket VARCHAR(64) PRIMARY KEY,
    hits INTEGER NOT NULL,
    until_ms BIGINT NOT NULL
);
CREATE INDEX workflow_quota_expiry ON workflow_quota(until_ms);
ALTER TABLE workflow_item ADD COLUMN completed_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE workflow_item ADD COLUMN retention_hold BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE workflow_item SET completed_at=(SELECT generated_at FROM workflow_report WHERE job_id=workflow_item.id)
 WHERE kind='job' AND current_value='succeeded';
CREATE INDEX workflow_cleanup ON workflow_item(kind,completed_at);
