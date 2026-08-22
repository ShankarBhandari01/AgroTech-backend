# Where a production unit's capture set should live

**Status:** decided and implemented — both pieces, in one `V47__production_units.sql`.
**Date:** 2026-08-22
**Supersedes the storage decision in:** `docs/plans/2026-08-22-fisheries-livestock-design.md`

**Decision taken:** tables, both pieces at once. Unmatched crop names are inserted into `crops`
during the backfill rather than parked. `fish_unit_species` keeps the `CHECK` rather than gaining a
reference table of its own. See *What was actually built* at the end.

## The question

V47 put every type's capture set in a `farms.details jsonb` column, and V48 folded crops in beside
it. The proposal is to replace that with real tables.

This document argues the case both ways and recommends. It exists because the earlier design
rejected tables in three sentences, and that rejection does not survive contact with what is
actually in the schema.

## Where the original rejection was wrong

The fisheries design rejected `fish_units` / `livestock_holdings` on the grounds that they would
"re-declare `tenant_id`, the RLS policy pair, region, latitude/longitude, size, photo,
`photo_lat`/`photo_lng`/`photo_verified`", and that reads would become "a three-way union".

Both claims were overstated:

- **Nothing gets re-declared.** These are *child* tables keyed to `farms.id`, not replacements for
  the farm row. Location, size, photo and photo verification stay exactly where they are. What a
  child table carries is `farm_id`, `tenant_id`, and the type-specific columns — nothing else.
- **It is a LEFT JOIN, not a union.** Every unit still has a `farms` row; the child table adds
  detail to it. "This farmer's production units" stays one query over `farms`.

The honest cost is real but different, and it is stated in *What it costs* below.

## What tips it: the `crops` table already exists, and today nothing can join to it

`crops (id, name, created_at)` is global reference data — no `tenant_id`, no RLS. It is live:
`crop_health.crop_id` is a foreign key into it, and the admin dashboard's per-region crop-health
breakdown joins through it.

A farmer's crops are stored as **free text** — `farms.crops` was a jsonb array of strings, and V48
moved the same strings into `details`. So:

```
crop_health.crop_id ──FK──> crops.id        "NDVI for maize in Kaduna"
farms.details->'crops' = ["Maize"]          a string that happens to look like it
```

**These cannot be joined.** The system cannot currently answer "show me crop-health risk for the
crops this farmer actually grows", because one side is a key and the other is a spelling. Nor can it
answer "how many farmers grow cassava" without a `jsonb` scan and an exact-string match that
`"cassava"`, `"Cassava"` and `"Cassava "` all defeat.

That is not a jsonb-versus-columns argument. It is a normalisation argument, and it was already lost
before fisheries existed — `farms.crops` should always have been a join table. There is even a
vestige of the right shape in the schema: `farmers_crops (farmer_id, crop_id)`, with a proper FK to
`crops`, dead since the farms split moved plot data off `farmer_profiles` (V15) and never rebuilt at
the farm level.

**This alone justifies the change for crops.** Fish and livestock are the weaker half of the case,
and are argued on their own merits below.

## The case for tables, stated fairly

| | `details jsonb` | Child tables |
| --- | --- | --- |
| Shape enforcement | Kotlin's parser only. Any other writer — the ML service, a psql session, a future import — can put anything in the column | The database enforces it, for every writer |
| Closed vocabularies | Enum values valid only because one Kotlin class says so | `CHECK` constraints, checked on write |
| Required fields | `feedAffordability` is mandatory because a Kotlin constructor says so | `NOT NULL`, and it means it |
| Queryability | "every farmer who cannot afford feed" is a jsonb scan | An indexed column |
| Joinable to reference data | No — crops are strings | Yes — `crop_id` FK, the whole point above |
| ML service's read | Parse JSON per row, per shape | `SELECT` columns, or a view |
| Cost of a spec change | Deploy Kotlin | A migration |
| Number of objects | 1 column | 4–5 tables + policies + entities + adapters |

The framework is a **build specification** with fixed vocabularies (§3.2, §4.1, §4.3). `details` was
chosen for a shape expected to move; a spec that names its values does not move that way. That
weakens the original argument considerably.

## Proposed shape

Five tables. Each carries `tenant_id` and the V36 policy pair, because they hold farmer data.

```sql
-- Crops: reuse the existing reference table. Replaces farms.crops / details->'crops',
-- and supersedes the dead farmers_crops at the level the data actually lives at.
CREATE TABLE farm_crops (
    farm_id   UUID NOT NULL REFERENCES farms(id) ON DELETE CASCADE,
    crop_id   UUID NOT NULL REFERENCES crops(id),
    tenant_id UUID NOT NULL,
    PRIMARY KEY (farm_id, crop_id)
);

-- Fish: 1:1 with its farm row, so farm_id IS the primary key. No surrogate id to carry around.
CREATE TABLE fish_units (
    farm_id            UUID PRIMARY KEY REFERENCES farms(id) ON DELETE CASCADE,
    tenant_id          UUID NOT NULL,
    culture_system     VARCHAR(20),   -- CHECK: EARTHEN_POND | CONCRETE_TANK | TARPAULIN_TANK | CAGE_OR_PEN
    unit_count         INTEGER,
    unit_size          TEXT,
    stocking_quantity  INTEGER,
    production_stage   VARCHAR(20),   -- CHECK: FINGERLING | JUVENILE | GROW_OUT | READY_FOR_HARVEST
    water_source       VARCHAR(20),   -- CHECK: BOREHOLE | WELL | RIVER_CREEK | RAIN_FED | OTHER
    feed_type          VARCHAR(30),   -- CHECK: COMMERCIAL_FLOATING | COMMERCIAL_SINKING | LOCALLY_FORMULATED | FARM_MADE
    feed_affordability VARCHAR(12) NOT NULL,  -- CHECK: AFFORD | STRUGGLING | CANNOT
    species_other      TEXT
);

CREATE TABLE fish_unit_species (
    farm_id   UUID NOT NULL REFERENCES fish_units(farm_id) ON DELETE CASCADE,
    species   VARCHAR(20) NOT NULL,   -- CHECK: CATFISH | TILAPIA | HETEROCLARIAS | OTHER
    tenant_id UUID NOT NULL,
    PRIMARY KEY (farm_id, species)
);

CREATE TABLE livestock_holdings (
    farm_id           UUID PRIMARY KEY REFERENCES farms(id) ON DELETE CASCADE,
    tenant_id         UUID NOT NULL,
    housing_system    VARCHAR(20),   -- CHECK: FREE_RANGE | SEMI_INTENSIVE | INTENSIVE
    water_access      VARCHAR(12),   -- CHECK: RELIABLE | UNRELIABLE
    veterinary_access VARCHAR(20),   -- CHECK: VET_AND_VACCINES | VACCINES_ONLY | NONE
    recent_loss_count INTEGER,
    recent_loss_cause VARCHAR(12)    -- CHECK: DISEASE | FLOOD | THEFT | UNKNOWN
);

-- The one genuinely 1:N thing in the framework: §4.3 wants count and feed PER animal type.
CREATE TABLE livestock_animals (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    farm_id            UUID NOT NULL REFERENCES livestock_holdings(farm_id) ON DELETE CASCADE,
    tenant_id          UUID NOT NULL,
    animal_type        VARCHAR(12) NOT NULL,  -- CHECK: POULTRY | GOATS | PIGS | CATTLE | RABBITS
    count              INTEGER NOT NULL DEFAULT 0,
    purpose            VARCHAR(12),           -- CHECK: MEAT | EGGS | BREEDING | DAIRY | MIXED
    feed_type          TEXT,                  -- free text per §4.3; the phrasing varies by area
    feed_affordability VARCHAR(12) NOT NULL,  -- CHECK: AFFORD | STRUGGLING | CANNOT
    UNIQUE (farm_id, animal_type)
);
```

`VARCHAR` + `CHECK` rather than native Postgres `ENUM`: the schema has two native enums
(`tenant_status`, `tenant_type`) and 21 CHECK constraints, so both have precedent, but
`ALTER TYPE … ADD VALUE` cannot run in a transaction and a value can never be removed. `CHECK` is the
house majority and the reversible one. `interventions_status_check` is the pattern to copy.

`farms.details` and `farms.production_type` — `production_type` **stays**. It is the discriminator,
and deriving it from "which child table has a row" would make every read guess.

## What it costs

This is where the change is genuinely expensive, and the estimate should be believed before agreeing
to it:

| Work | `details` today | Tables |
| --- | --- | --- |
| Migrations | 2 (written) | 1 rewritten + policies, grants, and a data migration for existing `farms.crops` |
| Kotlin entities | 0 (a String) | 5 entities |
| Ports + adapters | 0 | 5 (rule 3 forbids the domain touching Spring Data directly) |
| Write path | one `writeValueAsString` | delete-and-reinsert children inside the existing `@Transactional` |
| Read path | `'details', f.details::text` | correlated aggregates per type in the farmer projection, or a view |
| Rule 6 | 2 files | ~10 more files, one type each |
| Tests | 12 | materially more — every table's constraints are worth one |

Roughly a day's careful work against perhaps an hour for what exists. The output is better, and it
is not free.

**The crop data migration is the risky step.** `farms.crops` holds crop *names*, and `farm_crops`
needs `crops.id`. So the migration must match each string to a `crops` row case-insensitively and
trimmed, and decide what to do with the ones that do not match — insert them into `crops`, or park
them. `crops` is not seeded by any migration in this repository, so its contents differ per
environment and cannot be checked from here. Unmatched names must be reported by the migration
(`RAISE NOTICE`, the V38 pattern), never silently dropped: a farmer's crop list is field-collected
data.

## Recommendation

**Do it, in two separable pieces, crops first.**

1. **`farm_crops` now.** The strongest case, independent of fisheries, and it fixes a
   normalisation error that predates this work. It is what makes farmer crops joinable to
   `crop_health` and countable without a jsonb scan.
2. **`fish_units` / `livestock_holdings` / `livestock_animals` / `fish_unit_species` next.** The case
   is good but weaker, and it is the bulk of the cost. Nothing is lost by doing it second — capture
   ships dark either way until the ML service reads it.

Splitting them means piece 1 is reviewable and shippable on its own, and if the fisheries half is
deferred, `details` continues to serve the two types that are not yet built against.

**Rewrite V47/V48 rather than adding V49/V50.** Neither has been committed, let alone deployed —
they exist only in the working tree and a scratch database. Shipping "add a column" followed by
"drop the column we added" as permanent history, for a column that never reached an environment,
would leave a permanent record of a decision that was reversed before anyone depended on it.

## What was actually built

One migration, `V47__production_units.sql` — the earlier `V47__production_types.sql` and
`V48__crops_into_details.sql` were deleted rather than layered over, as recommended. Neither had been
committed or deployed.

Kotlin, all under `modules/users/farms/`:

| Layer | Files |
| --- | --- |
| Domain models | `ProductionType`, `FeedAffordability`, `FishUnit`, `LivestockHolding`, `LivestockAnimal` — enums nested inside the model they describe, except `FeedAffordability`, which both fish and livestock ask |
| Entities | `FarmCropEntity`, `FishUnitEntity`, `FishUnitSpeciesEntity`, `LivestockHoldingEntity`, `LivestockAnimalEntity` |
| Repositories | one R2DBC interface each; composite-key and `farm_id`-PK tables use explicit `@Query` inserts and upserts, because R2DBC's insert-vs-update decision is id-nullness and neither shape has a nullable surrogate id |
| Port | **one** — `FarmRepositoryPort`, extended. `Farm` is the aggregate: create/update write the children, reads load them. Five ports would let something hold half a production unit |

Two decisions worth knowing about, neither of them in the plan above:

- **Children are written replace-wise, and *all* types are cleared first.** An edit that drops an
  animal type has to remove the row, and changing a unit from LIVESTOCK to CROP must not leave a herd
  behind for a later read to find. `changing a unit's type leaves no herd behind` pins it.
- **Crop ids are validated before the insert**, via `existingCropIds`, so an unknown id is a 400
  naming the id rather than a `DataIntegrityViolationException` naming a constraint. That query reads
  the `crops` table directly from the farms module's own repository — a SQL join across a module
  boundary, not a Kotlin import, which is what `FarmerR2dbcRepository` already does with `users`.
  Importing `CropRepositoryPort` would have added a `users -> crops` edge that `ArchitectureRulesTest`
  rejects until baselined, to answer one question.

**The API takes crop ids, not names.** The migration inserts unmatched names because that is
one-off recovery of field-collected data; accepting free text at runtime would let "Maiz" become a
permanent reference row. An unknown id is refused instead.

## The frontend, resolved

`agri-ews` has been updated in the same pass (`~/Desktop/LaliShank/Projects/frontend/agri-ews`,
branch `feat/registration-drafts`).

The thing that made it cheap: **the form keeps crop NAMES**, and names are mapped to ids only at the
payload boundary. The picker, the validation, every saved draft and every display path stay in names,
so in-flight registration drafts still hydrate — the 30-day window is a non-issue.

| Change | Why |
| --- | --- |
| `useCropsQuery` / `useCropLookup` (`src/lib/queries/crops/crops.ts`) | The reference list, cached 30 min. Gives `idByName` and `nameById` |
| `toFarmPayload(f, idByName)` emits `cropIds` | The one place names become ids |
| `farmToDraft(f, nameById)` reads `cropIds`, still accepts a legacy `crops` array | What lets an old draft or a cached response render |
| `CropSelector` renders the fetched list | It was a hardcoded 13-name array. **That array was the de-facto source of truth for a reference table that already existed** — which is how crops became free text in the first place |
| Display paths (`FarmSummaryCard`, `UserProfileModal`, admin reviews) resolve ids to names | Otherwise a farmer's crops render blank |
| `V48__seed_crops.sql` | Seeds those 13 names. V47 made crops a foreign key; an empty `crops` table would mean an empty picker and a farmer who cannot record what they grow |

`CropSelector` deliberately renders **no options** when the list cannot load, rather than falling back
to the old hardcoded array: fallback chips would resolve to no id and be dropped from the payload in
silence, so the farmer would appear to have recorded their crops and would not have.

### A dead add-farmer flow, deleted rather than repaired

Tracing the crops change turned up `AddFarmerModal` posting `profile:` where the backend expects
`userProfile:`, with flat `crops`/`location`/`farmSize` fields instead of a `farms[]` array — broken
since the farms split, long before any of this.

It was never repaired, because it could not be reached: `/dashboard/farmers/page.tsx` is a
`redirect()` into the users directory, and the only thing rendering that modal was `FarmerPage`,
which no route imports. `FarmersTab` already renders `<UserComposer initialRoles={['FARMER']} />` —
the same job, done correctly.

Deleted: `farmers.tsx`, `add-farmers/add-farmer.modal.tsx`, `shared/useAddFarmerForm.ts` (zero
consumers) and `buildCreateFarmerPayload` (one consumer, that hook). **Net −995/+212 lines.**

Kept, because `FarmersTab` uses them: `FarmerProfileModal`, `FarmersTable`. `farmers.tsx` was not
purely dead — it also exported `InfoRow`, `StatusPill` and `advisories`, used by the live
`farmer-profile.tsx`. Those moved into that file, which was their only consumer. `advisories` is two
hardcoded 2025 notices shown identically on every farmer's profile; it is now labelled as the
placeholder it is rather than left looking like data.

Verified: `tsc --noEmit` clean, `eslint` 0 errors, and a full `next build` succeeds with every route
still resolving.

**Still not done:** no fisheries or livestock UI exists in `agri-ews` at all, so nothing there sends
`fish`/`livestock` yet. That is new screens, not a migration, and §6 of the framework puts it after
the crop loop anyway.

## Open question, as resolved

`fish_unit_species` stores species as a `CHECK`-constrained string, matching the framework's fixed
list of four. The alternative was a `fish_species` reference table mirroring `crops` — more
symmetrical, but the crops table earns its existence by being referenced from `crop_health` and
managed through an admin endpoint, whereas four spec-fixed values referenced from nowhere else would
be a table built for symmetry alone. **Resolved: the CHECK.** Revisit if species ever need per-tenant
management or gain their own health data, which is the same thing that justified `crops`.
