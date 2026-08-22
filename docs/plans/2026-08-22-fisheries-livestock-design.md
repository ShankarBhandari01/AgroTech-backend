# Fisheries and livestock

**Status:** built (capture); scoring pending the ML service reading the production-unit tables.
**Storage superseded by:** `docs/plans/2026-08-22-production-units-storage-analysis.md` — the
`details jsonb` column this document specifies was replaced by typed child tables before release. The
capture *fields* below are unchanged and still authoritative; only where they live has moved.
**Date:** 2026-08-22
**Source:** `docs/requirements/FarmerXential_Fisheries_Livestock_Framework.pdf`

## The problem

FarmerXential registers crop farmers. The framework adds two more farming types — fish farming
(aquaculture) and livestock (poultry, goats, pigs, cattle, rabbits) — and a farmer may do a mix of
all three.

The framework is emphatic about one thing: this is **not** a second system. Every farming type flows
through the pipeline that already exists — register → staging/approval → score → rank — and lands in
the same ranked register, on one comparable scale of need. What differs per type is the fields
captured and which factors raise the vulnerability score.

It is equally emphatic about timing (§6): crops and the working register-to-score loop remain the
immediate priority. This is documented now so it is ready and can honestly be described as a
designed, not-yet-built extension. **Nothing here is scheduled for implementation.**

## What already exists that this leans on

| Existing thing | What it gives us |
| --- | --- |
| `farms` (V14) | 1:N production units per farmer, with tenant, region, GPS, drawn polygon, size, photo + photo GPS verification, RLS. A pond and a herd need all of it |
| `farmer_profiles.verification_status` | The staging/approval gate. `PENDING → APPROVED/REJECTED`, unchanged |
| `farmer_profiles` | Person-level context the model already reads: household size, dependents, education, income band, support received, market access, distance to market |
| `registration_drafts` (V45) | Payload is opaque `jsonb` with no save-time validation, so a longer, type-branched form needs nothing from the drafts feature |
| `FARMER_RISK` / `FARMER_CROP_VULNERABILITY` jobs | Farmer-scoped: the wire payload is `{ farmer_id }` and the ML service reads the DB itself. A fish farmer already flows through them |

## Decisions taken

| Decision | Choice | Rationale |
| --- | --- | --- |
| Where a pond/herd is stored | A row in `farms`, with a new `production_type` discriminator | A pond and a paddock are production units with a location, a size, a photo and an owner. That is what `farms` already models, with RLS and photo verification attached |
| Type-specific fields | A child table per type, keyed to `farms.id` | Superseded decision — this originally said "one `details jsonb` column". See the storage analysis; the vocabularies are fixed by the framework, so `CHECK` constraints can enforce what a Kotlin parser was only promising |
| The farmer's farming type(s) | Derived: `SELECT DISTINCT production_type FROM farms WHERE farmer_profile_id = ?` | A stored copy on `farmer_profiles` is a second source of truth that drifts the moment a farmer adds a pond. "Mixed" needs no representation — it is what more than one distinct value means |
| Scoring | The existing model, reading the captured answers. No fisheries scorer, no livestock scorer | §5 is explicit: do NOT build separate scoring systems. One scale or the ranked register is meaningless |
| Feed signals | Captured as a `NOT NULL` column on `fish_units` and `livestock_animals`; the ML service derives the feature from it | `farmers_ml_profiles` is being retired, so a derived column has nowhere to live and would be built to be deleted. The backend's job is to capture the answer accurately and once |
| API surface | No new endpoints | Registration, drafts, approval and the ranked list are already the right shape. `FarmRequest` gains `productionType`, `cropIds`, `fish` and `livestock` |
| Satellite | Nothing to do | §5 rules satellite out for these types, and nothing in the code enqueues a coordinate-scoped job per unit anyway. See *Verification* |
| Derived feature columns | None, anywhere | See *How it reaches the score*. This is the decision the retirement of `farmers_ml_profiles` forces, and it makes the whole feature smaller |

## Reversed: this document once rejected `fish_units` and `livestock_holdings`

It argued that child tables would "re-declare `tenant_id`, the RLS policy pair, region,
latitude/longitude, size, photo" and turn reads into "a three-way union". Both claims were wrong:
child tables are keyed to `farms.id` and carry only `farm_id`, `tenant_id` and their own columns, and
the read is a LEFT JOIN because every unit still has a `farms` row.

The full argument, and what tipped it — a `crops` reference table that `crop_health` keys on, which
free-text crop names could never be joined to — is in
`docs/plans/2026-08-22-production-units-storage-analysis.md`. The tables were built.

What survives from the original reasoning is the naming cost: `farms` holds catfish ponds and keeps
its name, because renaming it and its Kotlin surface is a large mechanical diff across modules for a
word. **Read `farms` as "production unit".**

## Data model

Superseded — see `docs/plans/2026-08-22-production-units-storage-analysis.md` and
`V47__production_units.sql` for the tables as built. In short: `farms.production_type` is the
discriminator, and `farm_crops`, `fish_units` (+ `fish_unit_species`), `livestock_holdings` (+
`livestock_animals`) hold the capture sets, each with `tenant_id` and the V36 policy pair.

The capture *fields* documented below are unchanged and still authoritative — they are the
framework's, not ours. Only their storage moved, from keys in a jsonb object to columns with `CHECK`
constraints of the same vocabulary.

### Capture set for `CROP` — `farm_crops`

| Key | Values |
| --- | --- |
| `cropIds` | crop **ids** into the existing `crops` reference table — not names, so they join to `crop_health` |

The only optional capture set of the three. A pond with no feed answer cannot be scored, so it is
refused; a plot whose crops have not been recorded yet is an ordinary mid-registration state, and it
was optional before it moved.

### Capture set for `FISH` (§3.2) — `fish_units` + `fish_unit_species`

| Key | Values |
| --- | --- |
| `cultureSystem` | `EARTHEN_POND` / `CONCRETE_TANK` / `TARPAULIN_TANK` / `CAGE_OR_PEN` |
| `unitCount` | integer — how many ponds/tanks/cages |
| `unitSize` | free text — dimensions or volume. The site itself is the row's GPS |
| `species` | multi-select: `CATFISH` / `TILAPIA` / `HETEROCLARIAS` / `OTHER` |
| `speciesOther` | free text, required when `species` contains `OTHER` |
| `stockingQuantity` | integer — approximate fish currently stocked |
| `productionStage` | `FINGERLING` / `JUVENILE` / `GROW_OUT` / `READY_FOR_HARVEST` |
| `waterSource` | `BOREHOLE` / `WELL` / `RIVER_CREEK` / `RAIN_FED` / `OTHER` |
| `feedType` | `COMMERCIAL_FLOATING` / `COMMERCIAL_SINKING` / `LOCALLY_FORMULATED` / `FARM_MADE` |
| `feedAffordability` | `AFFORD` / `STRUGGLING` / `CANNOT` |

### Capture set for `LIVESTOCK` (§4.1) — `livestock_holdings` + `livestock_animals`

`animals` is an array — one entry per animal type kept, because feed and count are per type (§4.3).

| Key | Values |
| --- | --- |
| `animals[].type` | `POULTRY` / `GOATS` / `PIGS` / `CATTLE` / `RABBITS` |
| `animals[].count` | integer, approximate |
| `animals[].purpose` | `MEAT` / `EGGS` / `BREEDING` / `DAIRY` / `MIXED` |
| `animals[].feedType` | free text against the per-animal list in §4.3 |
| `animals[].feedAffordability` | `AFFORD` / `STRUGGLING` / `CANNOT` |
| `housingSystem` | `FREE_RANGE` / `SEMI_INTENSIVE` / `INTENSIVE` |
| `waterAccess` | `RELIABLE` / `UNRELIABLE` |
| `veterinaryAccess` | `VET_AND_VACCINES` / `VACCINES_ONLY` / `NONE` |
| `recentLosses` | `{ count, cause: DISEASE / FLOOD / THEFT / UNKNOWN }`, optional |

## How it reaches the score

The ML service reads the farmer's row set from the shared database — the job payload is only
`{ farmer_id }`. So "plugging into scoring" means having the answers in the database under names the
service can find. It does not mean adding a contract, and — since `farmers_ml_profiles` is being
retired — it does not mean adding a derived column either.

**The backend derives nothing.** Capture is the whole job. The unit tables hold what the farmer said, the
ML service turns that into features at scoring time, exactly as it must already do for household
size, education and market access once the retired table stops carrying them pre-computed.

That is not a shortcut, it is the only version that survives the retirement. A `feed_affordability`
column written by registration would have been built against a table scheduled for deletion, and a
derived value stored next to its source is a second copy that goes stale the moment an agent
corrects the answer — which is precisely the failure the retirement is removing.

What the ML service needs to compute, and from what — the reference the Python side implements
against, recorded here because this document is where the framework's intent was translated:

| Feature | Derived from |
| --- | --- |
| Livestock units (TLU) | Σ `animals[].count × TLU factor`, over every `LIVESTOCK` unit |
| Aquaculture units | Σ `unitCount` over every `FISH` unit |
| Feed affordability | The **worst** answer the farmer gave, across fish and every animal type. Worst, not mean: one collapsing enterprise is the distress signal, and averaging it against a healthy one hides exactly the farmer this system exists to find |
| Veterinary access | `veterinaryAccess != NONE` on any `LIVESTOCK` unit |
| Recent shock | `recentLosses.count > 0` on any `LIVESTOCK` unit |

TLU factors — cattle 0.7, pigs 0.2, goats 0.1, rabbits 0.02, poultry 0.01 — are FAO tropical
livestock units. They are a calibration knob rather than a constant of nature: a Delta smallholder's
scavenging bird is not the FAO reference animal, and the first season of field data will want them
tuned. They belong wherever the model's other weights live, which is now the ML service.

Everything else the framework lists as a vulnerability factor — flooding exposure, water pollution,
disease outbreak, fingerling access, dry-season feed scarcity, theft — is the model's weighting to
apply, from the unit tables plus the hazard layers the crop pipeline already feeds it. The backend's job
is to capture them accurately, not to score them.

One consequence worth stating plainly: **until the ML service reads the unit tables, capture ships dark.**
Rows accumulate and no score moves. That is the correct order — the alternative is a column written
for months by a backend nobody has taught the model to read either.

## Verification

Field and phone verification are primary for these types (§5); satellite is limited to confirming
flooding at a site and locating ponds. Two consequences:

- The existing farm-photo GPS check (`photo_lat`/`photo_lng`/`photo_verified`) carries the weight it
  already carries for crop plots. It needs no change — an agent's photo of a pond at the recorded
  coordinates is exactly the evidence §5 asks for.
- No satellite work is needed to keep ponds out of the Sentinel path, because nothing puts them
  there. `CROP_HEALTH` and `COLDSTART_COORDINATES` are enqueued only from
  `PredictionController` with coordinates the caller supplies; nothing iterates a farmer's units to
  raise them. The farmer-scoped jobs (`FARMER_RISK`, `FARMER_CROP_VULNERABILITY`) are the automatic
  ones, and they already cover every type. If a future sweep ever does enqueue crop health per unit,
  **that** is where the `production_type = 'CROP'` filter belongs.

## API

No new endpoints, no new controller.

`FarmRequest` gains `productionType: String? = null` (defaulting to `CROP` when absent) and
`cropIds: List<UUID>?`, `fish: FishUnit?` and `livestock: LivestockHolding?` — typed objects, not a
map. `FarmResponse` returns the same. The old `crops` array of names is removed from both; ids are
what can be joined to `crop_health`.

Validation lives in `FarmServiceImpl.saveFarmsForFarmer`, not in `SubmitGuards`. Both registration
(`RegisterUserUseCase`) and the edit flow (`UsersServiceImpl`) already route through that one method,
so a single guard there covers both paths; putting it in the registration guards would leave the
edit path accepting anything. What it checks is the pairing — a unit must carry its own type's object
and no other — plus that every `cropIds` entry is a real crop, so an unknown id is a 400 rather than a
foreign-key error. The vocabularies themselves are `CHECK` constraints, enforced whoever writes.
Nothing is validated on draft save — a draft is incomplete by definition.

## Testing

- One schema test that the migration applies and defaults every existing `farms` row to `CROP`.
- Parse tests per type: a valid payload becomes typed values, an out-of-enum value is a 400, and a
  unit that omits its feed answer is refused.
- One test that a request with no `productionType` is still stored as a crop plot — the guarantee
  every existing client payload depends on.
- One test that a farmer whose only unit is a pond still enqueues the farmer-scoped prediction — the
  path that carries every type through to a score.

## Out of scope

- Species-level or disease-specific scoring logic. §5 forbids a parallel scorer.
- **Any derived feature column.** The retirement of `farmers_ml_profiles` is what settles this; see
  *How it reaches the score*.
- Retiring `farmers_ml_profiles` itself. Separate work. `FarmersMlProfileEntity` and
  `FarmersMlProfileR2dbcRepository` are dead code today (`docs/ARCHITECTURE.md` already says so) and
  go with the table, not with this.
- A fisheries or livestock dashboard. These farmers appear in the existing ranked register.
- Wild-catch fishers. §3 covers farmed fish only.
- Renaming `farms`. Flagged above, deliberately not done.
- Phone-follow-up cycle tracking (§5). Real, and a separate design — it is a recurring survey
  feature, not a registration one.

## Risks

| Risk | Mitigation |
| --- | --- |
| The ML service must learn to read the unit tables before any of this affects a score | Capture ships dark first, which is stated rather than assumed. Rows accumulate; the model reads them when it is retrained. Nothing here changes an existing score |
| Deriving in the ML service means the TLU factors and the worst-answer rule live outside this repo | They are written down in *How it reaches the score* and travel with the framework PDF. A number agreed in a chat thread is the version that gets lost |
| Vocabulary drift between the API and the database | The `CHECK` constraints and the Kotlin enums list the same values; the schema test asserts an out-of-vocabulary insert is refused, so the two cannot silently diverge |
| `farms` holding ponds confuses the next reader | Stated in the migration comment and here. The alternative was a rename across every module |
