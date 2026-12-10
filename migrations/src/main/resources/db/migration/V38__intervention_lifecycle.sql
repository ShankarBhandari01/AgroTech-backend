-- Interventions become a thing with a life, not a row you can only append.
--
-- The table predates Flyway here (Nest/Drizzle, see baseline-version 1), so its shape is whatever
-- each environment happened to end up with rather than something this repository ever declared.
-- Checked before writing this: the Drizzle schema says `scheduled_date varchar(50)`, and a local
-- database created from the same lineage says `date`. Every step below therefore asks the
-- catalogue what it is looking at instead of assuming — an unguarded ALTER fails on exactly half
-- of them, and a migration that only runs on the developer's laptop is worse than none.

-- 1. scheduled_date -> date, but only where it is still text.
DO $$
DECLARE
    current_type text;
    unparseable  int;
BEGIN
    SELECT data_type INTO current_type
      FROM information_schema.columns
     WHERE table_name = 'interventions' AND column_name = 'scheduled_date';

    IF current_type = 'date' THEN
        RAISE NOTICE 'V38: scheduled_date is already a date; nothing to convert.';
        RETURN;
    END IF;

    -- Per-row, exception-swallowing cast. A plain ::date aborts the whole migration on the first
    -- value it dislikes — in production, with the application already stopped.
    CREATE FUNCTION pg_temp.try_date(t text) RETURNS date AS $fn$
    BEGIN
        -- substring, not the whole string: '2026-07-22T09:00:00Z' is a perfectly good intention to
        -- visit on the 22nd, and refusing it would discard data that reads fine as a day.
        RETURN substring(trim(t) FROM 1 FOR 10)::date;
    EXCEPTION WHEN others THEN
        RETURN NULL;
    END $fn$ LANGUAGE plpgsql;

    -- Say out loud what the conversion costs, before it costs it. A silent NULL here is how nobody
    -- finds out until a field agent misses a visit.
    EXECUTE $q$
        SELECT count(*) FROM interventions
         WHERE scheduled_date IS NOT NULL
           AND trim(scheduled_date) <> ''
           AND pg_temp.try_date(scheduled_date) IS NULL
    $q$ INTO unparseable;

    IF unparseable > 0 THEN
        RAISE NOTICE 'V38: % intervention row(s) have a scheduled_date that is not a date; '
                     'they are being set to NULL.', unparseable;
    END IF;

    EXECUTE 'ALTER TABLE interventions '
            'ALTER COLUMN scheduled_date TYPE date USING pg_temp.try_date(scheduled_date)';
END $$;

-- 2. Status becomes a closed set. Existing rows are normalised first: anything the application
--    never meant to write (case drift, an empty string, a word from an older vocabulary) becomes
--    'pending', the only safe landing spot because it is the one status that claims nothing.
UPDATE interventions
   SET status = lower(trim(status))
 WHERE status IS DISTINCT FROM lower(trim(status));

UPDATE interventions
   SET status = 'pending'
 WHERE status IS NULL
    OR status NOT IN ('pending', 'in_progress', 'completed', 'cancelled');

ALTER TABLE interventions
    ALTER COLUMN status SET DEFAULT 'pending';

ALTER TABLE interventions
    ALTER COLUMN status SET NOT NULL;

-- Re-runnable: ADD CONSTRAINT has no IF NOT EXISTS, and a half-applied V38 that someone repairs
-- by hand should not need the constraint dropped manually first.
ALTER TABLE interventions
    DROP CONSTRAINT IF EXISTS interventions_status_check;

ALTER TABLE interventions
    ADD CONSTRAINT interventions_status_check
        CHECK (status IN ('pending', 'in_progress', 'completed', 'cancelled'));

-- `type` is deliberately left free text. The original schema documented six values in a comment
-- and nothing has enforced them since, so a CHECK here would reject live rows on deploy. It wants
-- its own migration, after someone has looked at what is actually in the column.

-- 3. The list is filtered by status and ordered/ranged by schedule, per tenant. Neither had an
--    index, because until now the only query was "give me everything for this tenant".
CREATE INDEX IF NOT EXISTS interventions_tenant_status_idx
    ON interventions (tenant_id, status);

CREATE INDEX IF NOT EXISTS interventions_tenant_scheduled_idx
    ON interventions (tenant_id, scheduled_date);
