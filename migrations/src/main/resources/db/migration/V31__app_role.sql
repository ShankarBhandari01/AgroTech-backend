-- A database role for the application that is NOT a superuser and does NOT have BYPASSRLS.
--
-- This exists because row-level security is silently inert without it. A superuser bypasses every
-- policy unconditionally, and `postgres` — which the application connects as today — is one. Adding
-- policies while connected as a superuser produces a green build, a passing test suite, and exactly
-- zero isolation: every policy applies to nobody. FORCE ROW LEVEL SECURITY does not help either; it
-- subjects the table OWNER to policies, not a superuser.
--
-- Created NOLOGIN on purpose. A password in a migration is a credential in version control, and
-- this file is readable by everyone with the repo. Granting login is a deployment step:
--
--     ALTER ROLE agri_app LOGIN PASSWORD '<from your secret store>';
--
-- and the application then connects as agri_app while Flyway keeps connecting as the owner, which
-- is what lets migrations continue to run DDL and backfills that the app itself must not.
--
-- Until that step is taken this role is unused and nothing changes.

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'agri_app') THEN
        CREATE ROLE agri_app NOLOGIN;
    END IF;
END
$$;

DO $$
BEGIN
    EXECUTE format('GRANT CONNECT ON DATABASE %I TO agri_app', current_database());
END
$$;

GRANT USAGE ON SCHEMA public TO agri_app;

-- Data only. No DDL, no ownership: the application reads and writes rows, migrations change shapes.
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO agri_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO agri_app;

-- Tables added by later migrations must be reachable too, or the first migration after this one
-- that creates a table breaks the application at runtime rather than at deploy time. These apply to
-- objects created by the role running migrations, which is the same role running this statement.
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO agri_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT USAGE, SELECT ON SEQUENCES TO agri_app;
