CREATE TABLE workflow_account (
    id VARCHAR(36) PRIMARY KEY,
    username VARCHAR(64) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL
);
CREATE TABLE workflow_org (
    id VARCHAR(36) PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    admin_id VARCHAR(36) NOT NULL REFERENCES workflow_account(id)
);
CREATE TABLE workflow_member (
    org_id VARCHAR(36) NOT NULL REFERENCES workflow_org(id),
    account_id VARCHAR(36) NOT NULL REFERENCES workflow_account(id),
    access_level VARCHAR(10) NOT NULL CHECK (access_level IN ('viewer','editor')),
    PRIMARY KEY (org_id,account_id)
);
CREATE TABLE workflow_report (
    job_id VARCHAR(36) PRIMARY KEY REFERENCES workflow_item(id),
    note_id VARCHAR(36) NOT NULL,
    title VARCHAR(255) NOT NULL,
    revision BIGINT NOT NULL,
    generated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX workflow_pending ON workflow_item(kind,current_value,id);
CREATE INDEX workflow_expiry ON workflow_token(expires_at);
ALTER TABLE workflow_token ADD CONSTRAINT personal_session CHECK (owner_id NOT LIKE 'org:%');
