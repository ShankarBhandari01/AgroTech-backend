-- Seed the `crops` reference table with the crops the product has actually been offering.
--
-- Until now the picker in agri-ews was a hardcoded array of thirteen names (CROP_OPTIONS in
-- farmer-form.model.ts), and those names were stored as free text on the farm. So the frontend was
-- the de-facto source of truth for a reference table that already existed in this database and that
-- `crop_health.crop_id` keys on.
--
-- V47 made a farm's crops a foreign key into this table. That only works if the table has rows: an
-- empty `crops` means an empty picker and a farmer who cannot record what they grow. Hence this.
--
-- Idempotent and additive. Matching is case-insensitive and trimmed, the same rule V47's backfill
-- uses, so an environment that already has "maize" does not gain a second "Maize", and any crop an
-- admin added by hand is left exactly as it is.

INSERT INTO crops (name)
SELECT seed.name
  FROM (VALUES
        ('Maize'), ('Groundnut'), ('Rice'), ('Tomato'), ('Cowpea'), ('Millet'), ('Sesame'),
        ('Cassava'), ('Vegetables'), ('Pepper'), ('Cocoyam'), ('Sorghum'), ('Yam')
       ) AS seed(name)
 WHERE NOT EXISTS (
     SELECT 1 FROM crops existing
      WHERE lower(btrim(existing.name)) = lower(btrim(seed.name))
 );

DO $$
DECLARE
    total int;
BEGIN
    SELECT count(*) INTO total FROM crops;
    RAISE NOTICE 'V48: crops reference table now holds % row(s).', total;
END $$;
