-- Production units: a farm row is a crop plot, a fish pond or a livestock holding, and the
-- type-specific capture set lives in a table of its own.
--
-- See docs/plans/2026-08-22-production-units-storage-analysis.md for why this is tables rather than
-- a jsonb column. The short version: the vocabularies are fixed by the Fisheries & Livestock
-- Framework, so a CHECK constraint can enforce what a Kotlin parser was only promising; and crops
-- were free text next to a `crops` reference table that `crop_health` already keys on, which meant
-- nobody could join a farmer's crops to the health data for those crops.
--
-- `farms` keeps its name. Renaming it and its Kotlin surface is a large mechanical diff across
-- modules for a word. Read `farms` as "production unit".

-- ---------------------------------------------------------------- the discriminator

ALTER TABLE farms
    ADD COLUMN production_type VARCHAR(20) NOT NULL DEFAULT 'CROP'
        CONSTRAINT farms_production_type_check
        CHECK (production_type IN ('CROP', 'FISH', 'LIVESTOCK'));

-- The DEFAULT is the whole backfill: every row that existed before this migration is a crop plot,
-- and the default keeps inserts written against the old shape correct rather than merely accepted.

CREATE INDEX farms_production_type ON farms (farmer_profile_id, production_type);

-- ---------------------------------------------------------------- crops

-- Replaces farms.crops (a jsonb array of names) with a join onto the existing reference table, and
-- supersedes the long-dead farmers_crops at the level the data actually lives at: V15 moved plot
-- data off farmer_profiles onto farms, and the farmer-level join table was never rebuilt.
CREATE TABLE farm_crops (
    farm_id    UUID      NOT NULL REFERENCES farms(id) ON DELETE CASCADE,
    crop_id    UUID      NOT NULL REFERENCES crops(id),
    tenant_id  UUID      NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    PRIMARY KEY (farm_id, crop_id)
);

CREATE INDEX farm_crops_crop ON farm_crops (crop_id);

-- ---------------------------------------------------------------- fish (framework §3.2)

-- farm_id IS the primary key: a farm row is one production unit, so this is 1:1 and there is no
-- surrogate id worth carrying around.
CREATE TABLE fish_units (
    farm_id            UUID      PRIMARY KEY REFERENCES farms(id) ON DELETE CASCADE,
    tenant_id          UUID      NOT NULL,
    culture_system     VARCHAR(20)
        CHECK (culture_system IN ('EARTHEN_POND', 'CONCRETE_TANK', 'TARPAULIN_TANK', 'CAGE_OR_PEN')),
    unit_count         INTEGER,
    unit_size          TEXT,
    stocking_quantity  INTEGER,
    production_stage   VARCHAR(20)
        CHECK (production_stage IN ('FINGERLING', 'JUVENILE', 'GROW_OUT', 'READY_FOR_HARVEST')),
    water_source       VARCHAR(20)
        CHECK (water_source IN ('BOREHOLE', 'WELL', 'RIVER_CREEK', 'RAIN_FED', 'OTHER')),
    feed_type          VARCHAR(30)
        CHECK (feed_type IN ('COMMERCIAL_FLOATING', 'COMMERCIAL_SINKING', 'LOCALLY_FORMULATED', 'FARM_MADE')),
    -- NOT NULL, and it means it. Feed is the framework's strongest early distress signal (§3.4), so
    -- a pond with no answer is a registration nobody can score.
    feed_affordability VARCHAR(12) NOT NULL
        CHECK (feed_affordability IN ('AFFORD', 'STRUGGLING', 'CANNOT')),
    species_other      TEXT,
    created_at         TIMESTAMP NOT NULL DEFAULT now(),
    updated_at         TIMESTAMP NOT NULL DEFAULT now()
);

CREATE TABLE fish_unit_species (
    farm_id   UUID        NOT NULL REFERENCES fish_units(farm_id) ON DELETE CASCADE,
    species   VARCHAR(20) NOT NULL
        CHECK (species IN ('CATFISH', 'TILAPIA', 'HETEROCLARIAS', 'OTHER')),
    tenant_id UUID        NOT NULL,
    PRIMARY KEY (farm_id, species)
);

-- ---------------------------------------------------------------- livestock (framework §4.1)

CREATE TABLE livestock_holdings (
    farm_id           UUID      PRIMARY KEY REFERENCES farms(id) ON DELETE CASCADE,
    tenant_id         UUID      NOT NULL,
    housing_system    VARCHAR(20)
        CHECK (housing_system IN ('FREE_RANGE', 'SEMI_INTENSIVE', 'INTENSIVE')),
    water_access      VARCHAR(12)
        CHECK (water_access IN ('RELIABLE', 'UNRELIABLE')),
    veterinary_access VARCHAR(20)
        CHECK (veterinary_access IN ('VET_AND_VACCINES', 'VACCINES_ONLY', 'NONE')),
    recent_loss_count INTEGER,
    recent_loss_cause VARCHAR(12)
        CHECK (recent_loss_cause IN ('DISEASE', 'FLOOD', 'THEFT', 'UNKNOWN')),
    created_at        TIMESTAMP NOT NULL DEFAULT now(),
    updated_at        TIMESTAMP NOT NULL DEFAULT now()
);

-- The one genuinely 1:N thing in the framework: §4.3 wants a count and a feed answer PER animal
-- type, because a farmer forced off commercial poultry feed while their goats still graze fine is
-- exactly the mixed picture the score has to see.
CREATE TABLE livestock_animals (
    id                 UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    farm_id            UUID        NOT NULL REFERENCES livestock_holdings(farm_id) ON DELETE CASCADE,
    tenant_id          UUID        NOT NULL,
    animal_type        VARCHAR(12) NOT NULL
        CHECK (animal_type IN ('POULTRY', 'GOATS', 'PIGS', 'CATTLE', 'RABBITS')),
    animal_count       INTEGER     NOT NULL DEFAULT 0 CHECK (animal_count >= 0),
    purpose            VARCHAR(12)
        CHECK (purpose IN ('MEAT', 'EGGS', 'BREEDING', 'DAIRY', 'MIXED')),
    -- Free text per §4.3: the phrasing varies by area and species ("layer mash", "kitchen waste"),
    -- and the framework lists examples rather than a closed set.
    feed_type          TEXT,
    feed_affordability VARCHAR(12) NOT NULL
        CHECK (feed_affordability IN ('AFFORD', 'STRUGGLING', 'CANNOT')),
    created_at         TIMESTAMP   NOT NULL DEFAULT now(),
    -- One row per animal type per holding. Two "GOATS" rows would double a herd in every roll-up.
    UNIQUE (farm_id, animal_type)
);

-- ---------------------------------------------------------------- move the existing crop lists

-- farms.crops holds a jsonb array of crop NAMES as typed by whoever registered the farmer. This is
-- field-collected data, so nothing here discards a value silently: unknown names are added to the
-- reference table, and every count is reported.
DO $$
DECLARE
    total_values   int;
    new_crops      int;
    linked         int;
    unresolved     int;
BEGIN
    -- Every non-empty string in every farm's crops array, with its farm and tenant.
    CREATE TEMP TABLE crop_src ON COMMIT DROP AS
    SELECT f.id                        AS farm_id,
           f.tenant_id                 AS tenant_id,
           btrim(c.value #>> '{}')     AS raw
      FROM farms f
      CROSS JOIN LATERAL jsonb_array_elements(f.crops) AS c(value)
     WHERE f.crops IS NOT NULL
       AND jsonb_typeof(f.crops) = 'array'
       AND jsonb_typeof(c.value) = 'string'
       AND btrim(c.value #>> '{}') <> '';

    SELECT count(*) INTO total_values FROM crop_src;

    IF total_values = 0 THEN
        RAISE NOTICE 'V47: no farm crop lists to migrate.';
    ELSE
        -- Some deployments may have stored crop ids rather than names. Resolve those by id, and
        -- everything else by case-insensitive, trimmed name.
        CREATE TEMP TABLE crop_resolved ON COMMIT DROP AS
        SELECT s.farm_id,
               s.tenant_id,
               s.raw,
               COALESCE(
                   (SELECT x.id FROM crops x
                     WHERE s.raw ~ '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$'
                       AND x.id = s.raw::uuid),
                   (SELECT x.id FROM crops x
                     WHERE lower(btrim(x.name)) = lower(s.raw)
                     ORDER BY x.created_at LIMIT 1)
               ) AS crop_id
          FROM crop_src s;

        -- Names we have never seen become reference rows. Grouped case-insensitively so "Maize" and
        -- "maize" do not both arrive as new crops; the earliest-sorting spelling wins the display.
        WITH unknown_names AS (
            SELECT lower(raw) AS key, min(raw) AS display
              FROM crop_resolved
             WHERE crop_id IS NULL
             GROUP BY lower(raw)
        )
        INSERT INTO crops (name)
        SELECT display FROM unknown_names;

        GET DIAGNOSTICS new_crops = ROW_COUNT;

        IF new_crops > 0 THEN
            RAISE NOTICE 'V47: added % crop name(s) to the crops reference table.', new_crops;
        END IF;

        INSERT INTO farm_crops (farm_id, crop_id, tenant_id)
        SELECT DISTINCT r.farm_id,
               COALESCE(r.crop_id, (SELECT x.id FROM crops x
                                     WHERE lower(btrim(x.name)) = lower(r.raw)
                                     ORDER BY x.created_at LIMIT 1)),
               r.tenant_id
          FROM crop_resolved r
         WHERE COALESCE(r.crop_id, (SELECT x.id FROM crops x
                                     WHERE lower(btrim(x.name)) = lower(r.raw)
                                     ORDER BY x.created_at LIMIT 1)) IS NOT NULL
        ON CONFLICT DO NOTHING;

        GET DIAGNOSTICS linked = ROW_COUNT;

        SELECT count(*) INTO unresolved
          FROM crop_resolved r
         WHERE COALESCE(r.crop_id, (SELECT x.id FROM crops x
                                     WHERE lower(btrim(x.name)) = lower(r.raw)
                                     ORDER BY x.created_at LIMIT 1)) IS NULL;

        RAISE NOTICE 'V47: migrated % crop value(s) into % farm_crops row(s).', total_values, linked;

        -- Should be zero: anything unmatched was just inserted above. Saying so out loud is how
        -- anybody would ever find out otherwise, and a farmer's crop list is not guessable data.
        IF unresolved > 0 THEN
            RAISE WARNING 'V47: % farm crop value(s) could NOT be resolved to a crop and were not '
                          'migrated. The farms.crops column is about to be dropped.', unresolved;
        END IF;
    END IF;
END $$;

ALTER TABLE farms DROP COLUMN crops;

-- Left alone deliberately: farmer_profiles.crops, dead since V15 moved that data onto farms, and
-- farmers_crops, superseded by farm_crops above. Both are pre-split leftovers whose removal belongs
-- with the rest of that clean-up rather than inside this migration.

-- ---------------------------------------------------------------- isolation

-- The V36 policy shape, verbatim, on every table that holds farmer data. `crops` itself is global
-- reference data with no tenant column and is deliberately not touched.
ALTER TABLE farm_crops ENABLE ROW LEVEL SECURITY;
ALTER TABLE farm_crops FORCE ROW LEVEL SECURITY;
CREATE POLICY farm_crops_tenant_isolation ON farm_crops
    USING (tenant_id = app_current_tenant() OR app_platform_scope())
    WITH CHECK (tenant_id = app_current_tenant() OR app_platform_scope());

ALTER TABLE fish_units ENABLE ROW LEVEL SECURITY;
ALTER TABLE fish_units FORCE ROW LEVEL SECURITY;
CREATE POLICY fish_units_tenant_isolation ON fish_units
    USING (tenant_id = app_current_tenant() OR app_platform_scope())
    WITH CHECK (tenant_id = app_current_tenant() OR app_platform_scope());

ALTER TABLE fish_unit_species ENABLE ROW LEVEL SECURITY;
ALTER TABLE fish_unit_species FORCE ROW LEVEL SECURITY;
CREATE POLICY fish_unit_species_tenant_isolation ON fish_unit_species
    USING (tenant_id = app_current_tenant() OR app_platform_scope())
    WITH CHECK (tenant_id = app_current_tenant() OR app_platform_scope());

ALTER TABLE livestock_holdings ENABLE ROW LEVEL SECURITY;
ALTER TABLE livestock_holdings FORCE ROW LEVEL SECURITY;
CREATE POLICY livestock_holdings_tenant_isolation ON livestock_holdings
    USING (tenant_id = app_current_tenant() OR app_platform_scope())
    WITH CHECK (tenant_id = app_current_tenant() OR app_platform_scope());

ALTER TABLE livestock_animals ENABLE ROW LEVEL SECURITY;
ALTER TABLE livestock_animals FORCE ROW LEVEL SECURITY;
CREATE POLICY livestock_animals_tenant_isolation ON livestock_animals
    USING (tenant_id = app_current_tenant() OR app_platform_scope())
    WITH CHECK (tenant_id = app_current_tenant() OR app_platform_scope());

-- V31 sets default privileges for agri_app, but those only apply to tables created by the role that
-- declared them. Granting explicitly is what V45 does, for the same reason.
GRANT SELECT, INSERT, UPDATE, DELETE ON farm_crops         TO agri_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fish_units         TO agri_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fish_unit_species  TO agri_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON livestock_holdings TO agri_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON livestock_animals  TO agri_app;
-- Reading the reference table is needed to resolve crop ids on write.
GRANT SELECT ON crops TO agri_app;
