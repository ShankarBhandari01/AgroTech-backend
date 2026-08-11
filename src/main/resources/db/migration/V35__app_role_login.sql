-- Everything agri_app needs before the application can actually connect as it.
--
-- LOGIN is granted here; a password is NOT. A password in a migration is a credential in version
-- control, and this grant is useless without one under scram/md5 authentication — which is the
-- intended failure direction. A deployment that has not run
--
--     ALTER ROLE agri_app PASSWORD '<from your secret store>';
--
-- fails to start with an authentication error, loudly, rather than starting up connected as
-- something that bypasses every policy.

ALTER ROLE agri_app WITH LOGIN;

-- FieldRetentionJob manages worker_locations partitions from the running application: it creates
-- the next three months (CREATE TABLE ... PARTITION OF) and drops those past the retention window.
-- Both are DDL, and attaching a partition additionally requires owning the parent table — so the
-- role that runs that job has to own worker_locations, and needs CREATE on the schema to make the
-- partition tables at all.
--
-- This is a real widening of what the application may do, and it is deliberate rather than
-- incidental: without it the job fails every night, no partition exists for the next month, and
-- location writes start failing at a month boundary — a delayed break in place of an immediate one.
-- The alternative is moving partition management out of the application entirely, which is a
-- larger change than switching a database user.
GRANT CREATE ON SCHEMA public TO agri_app;

ALTER TABLE worker_locations OWNER TO agri_app;

DO $$
DECLARE part text;
BEGIN
    FOR part IN
        SELECT c.relname
          FROM pg_class c
          JOIN pg_inherits i ON i.inhrelid = c.oid
          JOIN pg_class p ON p.oid = i.inhparent
         WHERE p.relname = 'worker_locations'
    LOOP
        EXECUTE format('ALTER TABLE %I OWNER TO agri_app', part);
    END LOOP;
END
$$;
