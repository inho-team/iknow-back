ALTER TABLE approval_request ADD COLUMN evidence text;
UPDATE approval_request SET evidence='' WHERE evidence IS NULL;
ALTER TABLE approval_request ALTER COLUMN evidence SET DEFAULT '';
ALTER TABLE approval_request ALTER COLUMN evidence SET NOT NULL;
