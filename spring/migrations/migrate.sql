BEGIN;
SET LOCAL lock_timeout='5s';
SET LOCAL statement_timeout='60s';
SELECT pg_advisory_xact_lock(82047401);
CREATE TABLE IF NOT EXISTS workflow_migration (
    version INTEGER PRIMARY KEY, digest VARCHAR(64) NOT NULL,
    applied_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
SELECT EXISTS(SELECT 1 FROM workflow_migration WHERE version=2) AS applied,
       EXISTS(SELECT 1 FROM workflow_migration WHERE version=2 AND digest=:'digest') AS matches
\gset
\if :applied
  \if :matches
    \echo 'Workflow schema v2 is already installed.'
  \else
    DO $$ BEGIN RAISE EXCEPTION 'Workflow migration digest mismatch'; END $$;
  \endif
\else
  SELECT to_regclass('workflow_item') IS NULL AS fresh
  \gset
  \if :fresh
    \ir ../example/core/application/src/storage/resources/schema.sql
  \endif
  LOCK TABLE workflow_item, workflow_token IN SHARE ROW EXCLUSIVE MODE;
  DO $$
  BEGIN
    IF EXISTS (SELECT 1 FROM workflow_item WHERE owner_id LIKE 'org:%') THEN
      RAISE EXCEPTION 'Existing owners conflict with reserved organization namespace';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='workflow_item'::regclass
        AND contype='u' AND pg_get_constraintdef(oid)='UNIQUE (owner_id, kind, request_key)') THEN
      RAISE EXCEPTION 'Missing v1 idempotency constraint';
    END IF;
  END $$;
  SELECT id,owner_id,kind,request_key,original_value,current_value,revision FROM workflow_item LIMIT 0;
  SELECT token_hash,owner_id,expires_at FROM workflow_token LIMIT 0;
  \ir ../example/core/application/src/storage/resources/workflows-v2.sql
  INSERT INTO workflow_migration(version,digest) VALUES(2,:'digest');
\endif
SELECT EXISTS(SELECT 1 FROM workflow_migration WHERE version=3) AS applied3,
       EXISTS(SELECT 1 FROM workflow_migration WHERE version=3 AND digest=:'digest3') AS matches3
\gset
\if :applied3
  \if :matches3
    \echo 'Workflow schema v3 is already installed.'
  \else
    DO $$ BEGIN RAISE EXCEPTION 'Workflow v3 migration digest mismatch'; END $$;
  \endif
\else
  \ir ../example/core/application/src/storage/resources/workflows-v3.sql
  INSERT INTO workflow_migration(version,digest) VALUES(3,:'digest3');
\endif
COMMIT;
