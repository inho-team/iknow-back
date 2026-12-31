CREATE TABLE approval_member(
 org_id text NOT NULL, actor text NOT NULL,
 role text NOT NULL CHECK(role IN ('REQUESTER','APPROVER','ADMIN','AUDITOR')),
 PRIMARY KEY(org_id,actor)
);
CREATE TABLE approval_request(
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), org_id text NOT NULL, created_by text NOT NULL,
 request_key text NOT NULL, original jsonb NOT NULL, title text NOT NULL, category text NOT NULL,
 amount_minor bigint NOT NULL CHECK(amount_minor>0), currency char(3) NOT NULL,
 status text NOT NULL DEFAULT 'DRAFT' CHECK(status IN ('DRAFT','SUBMITTED','CANCELLED','APPROVED','REJECTED','PAID')),
 version bigint NOT NULL DEFAULT 1, created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 submitted_at timestamptz, decided_at timestamptz, decided_by text, paid_at timestamptz,
 UNIQUE(org_id,created_by,request_key)
);
CREATE INDEX approval_created ON approval_request(org_id,created_at DESC,id DESC);
CREATE INDEX approval_amount ON approval_request(org_id,amount_minor DESC,id DESC);
CREATE INDEX approval_status ON approval_request(org_id,status,created_at DESC,id DESC);
CREATE INDEX approval_category ON approval_request(org_id,category,created_at DESC,id DESC);
CREATE INDEX approval_paid ON approval_request(org_id,paid_at,id) WHERE status='PAID';
CREATE TABLE approval_audit(
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, org_id text NOT NULL, request_id uuid NOT NULL,
 actor text NOT NULL, action text NOT NULL, from_state text, to_state text NOT NULL, comment text,
 correlation text NOT NULL, occurred_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX approval_history ON approval_audit(org_id,occurred_at DESC,id DESC);
CREATE INDEX approval_history_request ON approval_audit(org_id,request_id,occurred_at DESC,id DESC);
CREATE FUNCTION approval_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Approval audit is append-only'; END $$;
CREATE TRIGGER immutable_audit BEFORE UPDATE OR DELETE OR TRUNCATE ON approval_audit
FOR EACH STATEMENT EXECUTE FUNCTION approval_immutable();
REVOKE UPDATE,DELETE,TRUNCATE ON approval_audit FROM PUBLIC;
CREATE TABLE settlement_report(
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), org_id text NOT NULL, actor text NOT NULL,
 request_key text NOT NULL, starts date NOT NULL, ends date NOT NULL, status text NOT NULL DEFAULT 'pending',
 requested_at timestamptz NOT NULL DEFAULT clock_timestamp(), UNIQUE(org_id,actor,request_key)
);
CREATE TABLE settlement_line(
 report_id uuid REFERENCES settlement_report,request_id uuid NOT NULL,amount_minor bigint NOT NULL,currency char(3) NOT NULL,
 PRIMARY KEY(report_id,request_id)
);
CREATE TABLE approval_outbox(
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,org_id text NOT NULL,subject uuid NOT NULL,event text NOT NULL,
 attempts int NOT NULL DEFAULT 0,next_attempt_at timestamptz NOT NULL DEFAULT now(),
 status text NOT NULL DEFAULT 'pending' CHECK(status IN ('pending','processing','done','dead')), finished_at timestamptz
);
CREATE INDEX approval_due ON approval_outbox(next_attempt_at,id) WHERE status='pending';
