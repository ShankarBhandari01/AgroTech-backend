-- Enrichment columns for the activity log.
--
-- All nullable and all unpopulated by this migration: every existing row predates them, and the
-- code that fills them is a separate change. Storage first means that change is a code change
-- rather than a code change plus a migration.
--
-- Only fields worth filtering or grouping by get a real column. Anything else belongs in the
-- `details` jsonb that already exists — which is why there is no column for, say, a request body.

ALTER TABLE user_activity_logs
    -- CREATE | UPDATE | DELETE | VIEW | APPROVE | REJECT | LOGIN | LOGOUT ...
    -- Deliberately text rather than an enum: a new action type must not require a migration, and
    -- adding a value to an enum under load takes a lock nobody wants on an audit write path.
    ADD COLUMN IF NOT EXISTS action_type   varchar(40),
    ADD COLUMN IF NOT EXISTS entity_type   varchar(60),
    -- Denormalised on purpose. "Approved farmer 7830aa3f-..." is worthless once that farmer is
    -- deleted, and a join that resolves the name returns nothing at exactly that moment.
    ADD COLUMN IF NOT EXISTS entity_label  varchar(200),
    -- { "status": { "from": "PENDING", "to": "APPROVED" } }
    ADD COLUMN IF NOT EXISTS changes       jsonb,
    ADD COLUMN IF NOT EXISTS geo_country   varchar(80),
    ADD COLUMN IF NOT EXISTS geo_region    varchar(120),
    ADD COLUMN IF NOT EXISTS geo_city      varchar(120),
    ADD COLUMN IF NOT EXISTS device_type   varchar(20),
    ADD COLUMN IF NOT EXISTS os_name       varchar(60),
    ADD COLUMN IF NOT EXISTS browser_name  varchar(60);

COMMENT ON COLUMN user_activity_logs.entity_label IS
    'Human-readable name of the affected record AT THE TIME of the action. Denormalised so the row still reads as evidence after the record is deleted.';

COMMENT ON COLUMN user_activity_logs.changes IS
    'Before/after for the fields a write actually changed. Not the request body: only known fields, so size and exposure are both bounded.';
