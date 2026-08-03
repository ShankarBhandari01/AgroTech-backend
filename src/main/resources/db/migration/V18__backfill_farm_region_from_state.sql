-- Backfill region_id for existing farms that were saved before region-derivation existed.
--
-- Regions are the 37 Nigerian states + FCT, named "<State> State" (e.g. "Kaduna State") and
-- "Federal Capital Territory", while farms.state holds the bare value ("Kaduna", "FCT"/"Abuja").
-- Match all three forms, case-insensitively. Only touches rows that still have no region and a
-- resolvable state — everything else is left untouched (no guessing). Mirrors FarmServiceImpl.resolveRegionId.
UPDATE farms f
SET region_id = r.id
FROM regions r
WHERE f.region_id IS NULL
  AND f.state IS NOT NULL
  AND btrim(f.state) <> ''
  AND (
        lower(r.name) = lower(btrim(f.state))
     OR lower(r.name) = lower(btrim(f.state) || ' State')
     OR (lower(btrim(f.state)) IN ('fct', 'abuja') AND lower(r.name) = 'federal capital territory')
  );
