SELECT EXISTS(SELECT FROM workflow_migration WHERE version=:v) AS done,
       EXISTS(SELECT FROM workflow_migration WHERE version=:v AND digest=:'checksum') AS valid,
       EXISTS(SELECT FROM workflow_migration WHERE version>:v) AS gap
\gset
\if :done
  \if :valid
    \echo 'Verified workflow migration' :v
  \else
    DO $$ BEGIN RAISE EXCEPTION 'Migration checksum mismatch'; END $$;
  \endif
\else
  \if :gap
    DO $$ BEGIN RAISE EXCEPTION 'Missing migration history'; END $$;
  \endif
  \i :script
  INSERT INTO workflow_migration(version,digest) VALUES(:v,:'checksum');
\endif
