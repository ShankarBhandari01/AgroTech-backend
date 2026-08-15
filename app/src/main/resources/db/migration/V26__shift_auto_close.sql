-- Abandoned shifts.
--
-- Nothing closed a shift whose device died, was lost, or had the app force-quit: ended_at stayed
-- null forever. That worker reads as permanently on duty, the partial unique index blocks them
-- starting tomorrow's shift, and ingest would keep accepting fixes days later.
--
-- The flag matters as much as the close. Setting ended_at alone would make the record claim the
-- worker ended their own shift, which is exactly the sort of quiet fiction that matters when a
-- shift record is used to judge someone's day.
ALTER TABLE worker_shifts
    ADD COLUMN IF NOT EXISTS auto_closed BOOLEAN NOT NULL DEFAULT false;

COMMENT ON COLUMN worker_shifts.auto_closed IS
    'True when FieldRetentionJob closed this shift after it exceeded the maximum duration, rather than the worker ending it.';
