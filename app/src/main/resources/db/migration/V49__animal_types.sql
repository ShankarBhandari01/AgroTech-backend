-- Animal types become reference data, carrying the weight the vulnerability score needs.
--
-- V47 fixed the five types in a CHECK constraint, so adding one meant a migration and a deploy —
-- a farmer keeping ducks simply could not be recorded. This makes them a catalogue, the way crops
-- already are.
--
-- The reason it is not just a name: the score converts a mixed herd into Tropical Livestock Units,
-- and that conversion is per type (1 TLU = one 250 kg animal, so cattle 0.7, poultry 0.01). If the
-- type were only a name, an admin adding 'DUCKS' would create a type the model has no factor for,
-- and 200 ducks would contribute ZERO to that farmer's livestock units — silent under-scoring, in a
-- system whose whole job is finding the most vulnerable farmers. Carrying `tlu_factor` on the row
-- makes stating the weight part of adding the type.
--
-- It also moves those five numbers out of a markdown file. Until now they existed only in
-- docs/plans/2026-08-22-fisheries-livestock-design.md, described there as a calibration knob that a
-- season of field data should tune. A column is what makes tuning it not require a release.

CREATE TABLE animal_types (
    id         UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    name       VARCHAR(40)   NOT NULL,
    -- Positive and bounded: a factor of 0 would silently erase the animal from every roll-up, which
    -- is the exact failure this table exists to prevent.
    tlu_factor NUMERIC(5,3)  NOT NULL CHECK (tlu_factor > 0 AND tlu_factor <= 20),
    created_at TIMESTAMP     NOT NULL DEFAULT now()
);

-- Trimmed and case-insensitive, the same identity rule crops use — so "Goats" and "goats " cannot
-- both exist and split a herd across two types.
CREATE UNIQUE INDEX animal_types_name_unique ON animal_types (lower(btrim(name)));

-- FAO/ILRI tropical livestock units. Cattle, pigs, goats and poultry are the standard figures;
-- rabbits are an interpolation, because the FAO tables do not list them. All five are a starting
-- point for the Niger Delta rather than settled truth: a scavenging local bird is well under the
-- reference animal 0.01 was derived from.
INSERT INTO animal_types (name, tlu_factor) VALUES
    ('Cattle',  0.700),
    ('Pigs',    0.200),
    ('Goats',   0.100),
    ('Rabbits', 0.020),
    ('Poultry', 0.010);

ALTER TABLE livestock_animals ADD COLUMN animal_type_id UUID REFERENCES animal_types(id);

UPDATE livestock_animals la
   SET animal_type_id = at.id
  FROM animal_types at
 WHERE upper(btrim(at.name)) = la.animal_type;

DO $$
DECLARE
    orphaned int;
BEGIN
    SELECT count(*) INTO orphaned FROM livestock_animals WHERE animal_type_id IS NULL;
    IF orphaned > 0 THEN
        -- Cannot happen: the CHECK about to be dropped allowed only the five seeded above. Said out
        -- loud anyway, because the alternative to noticing is a NOT NULL that fails mid-deploy.
        RAISE EXCEPTION 'V49: % livestock_animals row(s) have an animal_type outside the seeded five.', orphaned;
    END IF;
END $$;

ALTER TABLE livestock_animals ALTER COLUMN animal_type_id SET NOT NULL;

-- Dropping the column takes its CHECK and the UNIQUE (farm_id, animal_type) with it.
ALTER TABLE livestock_animals DROP COLUMN animal_type;

-- Restated against the new column: two rows for the same type would double that herd in every
-- roll-up, which is what the original constraint was there to stop.
ALTER TABLE livestock_animals
    ADD CONSTRAINT livestock_animals_farm_type_unique UNIQUE (farm_id, animal_type_id);

CREATE INDEX livestock_animals_animal_type ON livestock_animals (animal_type_id);

-- ---------------------------------------------------------------- grants
--
-- animal_types is global reference data with no tenant column, exactly like crops and specialties,
-- so it carries no RLS policy. It does need write access for the admin screen.
GRANT SELECT, INSERT, UPDATE, DELETE ON animal_types TO agri_app;

-- Corrects V47. That migration granted only SELECT on `crops`, which was right while the endpoint
-- was read-only — it stopped being right the moment crop create/rename/delete shipped. The gap was
-- invisible to the test suite because the migration tests connect as a superuser, which bypasses
-- privilege checks along with RLS; it would have surfaced in production as "permission denied for
-- table crops" the first time an admin added one.
GRANT SELECT, INSERT, UPDATE, DELETE ON crops TO agri_app;
