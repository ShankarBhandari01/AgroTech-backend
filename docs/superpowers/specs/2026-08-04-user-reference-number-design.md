# User Reference Number — Design

**Date:** 2026-08-04
**Status:** Approved (design), pending implementation plan
**Scope:** Backend (Kotlin / Spring WebFlux, branch `kotlin`)

## Problem

Users currently have only a UUID primary key — not something a person can read out
over the phone, quote to support, or memorize. We want a short, human-readable,
**memorable** identifier for every user (except guests), assigned by the system.

## Principle

An identifier's job is to be a **stable handle** that other records (audit logs,
support, references) can point at for the life of the account. So the readable part
must encode only **immutable** facts — never a mutable attribute like a user's exact
role. (Same reasoning as Stripe's `cus_`: the prefix says *what kind of thing it is*,
never *what state it's in*.)

In this domain there are two stable populations; a person's specific role can change
within the staff population, but the population itself does not:

| Population | Prefix | Who |
|-----------|--------|-----|
| Farmer    | `FRM`  | any user holding the `FARMER` role (the end-user / registration number) |
| Staff     | `STF`  | office, extension, admin, super-admin, owner — any operator role |
| *(Guest)* | —      | `GUEST`-only users get **no** reference number (transient) |

A staff member keeps their `STF-000002` for life even after a promotion
(extension worker → admin) — no renumbering, no broken references — because the prefix
encodes the stable fact (farmer vs staff), not the mutable one (their exact role).

## Format

```
<TENANT>-<PREFIX>-<zero-padded sequence>
FX-FRM-000123      FX-STF-000045
```

- A **tenant component** leads the ID so it is self-describing and globally unique (a
  number read in isolation reveals its org and can't be confused with another tenant's).
- Sequence is **per (tenant, population)** — restarts at 1 for each org, so numbers stay
  small and memorable.

### Tenant component (decided: short tenant code)

A dedicated short **`tenants.code`** leads the ID, so numbers stay memorable
(`FX-FRM-000123`, not the long slug). Tenants already have a `slug`
(`NOT NULL`, `^[a-z0-9-]+$`, e.g. `farmerxential-org`); the code is derived from it but
kept short:

```sql
tenants.code   VARCHAR(6)   -- 2–6 chars, ^[A-Z0-9]+$ (no hyphens), globally UNIQUE
```

- **Set at tenant creation**, defaulted from the slug (see below), overridable in the
  create request; **globally unique** (it must identify exactly one org across the
  platform, since it leads a self-describing ID).
- **Treated as immutable after creation** — editing it is *out of scope* here. This is
  deliberate: `users.reference_no` stores the full formatted string, so a code change
  would strand every already-issued number. Freezing the code keeps every user's ID
  stable for life.
- **No hyphens** in the code, so the three ID segments (`CODE-PREFIX-SEQ`) parse
  unambiguously by splitting on `-`.

**Default derivation from slug** (at creation and in the tenant backfill): uppercase the
slug, drop non-alphanumerics, take the first 4 chars; on collision, append the smallest
digit that makes it unique. Example: `farmerxential-org` → `FARM`. Admins may pass a
nicer code (e.g. `FX`) in the create request instead. Uniqueness is enforced by a
constraint regardless of source.

- Zero-padded to a **minimum** width of 6 digits (capacity 999,999 before it grows to 7
  digits; padding is a minimum, never a truncation).
- **Globally unique string** — the leading tenant code (itself globally unique) makes the
  full `reference_no` unique across the whole platform, even though the numeric sequence
  is per (tenant, population). Guarded by `UNIQUE (tenant_id, reference_no)`.
- **Immutable** — assigned once at user creation, never changed by any edit or role
  change.

## Data model

One column on `users` (role-agnostic home; keeping it on `users` — not a role profile
table — means it survives any role change):

```sql
users.reference_no   TEXT   -- full string "FX-FRM-000123" / "FX-STF-000045"; NULL for guests
UNIQUE (tenant_id, reference_no)   -- partial index WHERE reference_no IS NOT NULL
```

`reference_no` stores the **full formatted string** (`CODE-PREFIX-SEQ`), denormalized so
reads never need to re-join the tenant. Because the tenant code is immutable, this string
never goes stale. The generation mechanism, counter table, and per-(tenant,population)
uniqueness are independent of the tenant segment — the code is a presentation prefix; the
sequence itself is per (tenant, population).

A counter table holds the per-population high-water mark per tenant:

```sql
reference_counters (
    tenant_id  UUID        NOT NULL,
    population VARCHAR(16) NOT NULL,   -- 'FARMER' | 'STAFF'
    last_seq   BIGINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (tenant_id, population)
)
```

## Number generation (the core mechanism)

Allocate the next sequence with a single atomic upsert-returning statement, run **inside
the same transaction** as the user creation:

```sql
INSERT INTO reference_counters (tenant_id, population, last_seq)
VALUES (:tenantId, :population, 1)
ON CONFLICT (tenant_id, population)
DO UPDATE SET last_seq = reference_counters.last_seq + 1
RETURNING last_seq;
```

- **Atomic** under concurrent registrations: the `ON CONFLICT DO UPDATE` takes a row
  lock, so two simultaneous signups in the same tenant/population get distinct numbers.
- **Creates the counter row on first use** — no seeding required for new tenants.
- **Transactional** with the user insert: if registration rolls back, the number isn't
  durably consumed in a way that produces a visible-but-orphaned row. Gaps on rollback
  are acceptable — the ID is promised to be *unique and memorable*, not *gapless*.

Rejected alternatives: one Postgres sequence per tenant (dynamic per-tenant DDL, messy);
Redis `INCR` (can diverge from the DB on rollback / data loss). The counter row is the
standard transactional approach and upgrades cleanly to Hi/Lo block allocation later if
contention ever matters.

## Population derivation

At creation, from the roles being assigned:

```
FARMER  in roles                     -> FARMER  (prefix FRM)
else any of {OFFICE_USER, EXTENSION_WORKER,
             ADMIN, SUPER_ADMIN, OWNER}  -> STAFF   (prefix STF)
else (GUEST only / none)             -> no reference number (NULL)
```

A user holding both `FARMER` and a staff role classifies as `FARMER` (farmer identity
dominates; the beneficiary/operator crossover is rare and the prefix is fixed at
creation regardless).

## Assignment flow

**New users** — in `RegisterUserUseCase.execute`, after the user row is saved and roles
are known, derive the population, allocate the next sequence, format, and set
`users.reference_no`, all within the existing `@Transactional`. Guest-only users are
left `NULL`.

**Migrations run in two ordered steps — tenant code is a prerequisite of the reference
numbers (which embed it).**

**V22 — tenant code.** Add `tenants.code`, backfill each existing tenant a unique code
derived from its slug (uppercase, alnum-only, first 4 chars; append the smallest digit on
collision), then enforce `NOT NULL` + `UNIQUE`.

```sql
ALTER TABLE tenants ADD COLUMN IF NOT EXISTS code VARCHAR(6);

-- Deterministic default from slug, de-duplicated by row_number over collisions.
WITH base AS (
    SELECT id, upper(left(regexp_replace(slug, '[^a-zA-Z0-9]', '', 'g'), 4)) AS raw
    FROM tenants WHERE code IS NULL
),
deduped AS (
    SELECT id, raw,
        row_number() OVER (PARTITION BY raw ORDER BY id) AS rn
    FROM base
)
UPDATE tenants t
SET code = CASE WHEN d.rn = 1 THEN d.raw ELSE d.raw || (d.rn - 1)::text END
FROM deduped d WHERE t.id = d.id;

ALTER TABLE tenants ALTER COLUMN code SET NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tenants_code ON tenants (code);
```

> Collision handling above is best-effort for the common case; a tenant whose derived
> code + digit still collides (rare) is resolved manually before the `UNIQUE` index is
> added. The implementation plan calls this out as a migration pre-check.

**V23 — reference numbers.** Classify each user by current roles, number them per
`(tenant, population)` in signup order, write the full `CODE-PREFIX-SEQ` string, and seed
`reference_counters` to the max sequence per `(tenant, population)`. Fills only `NULL`s.

```sql
ALTER TABLE users ADD COLUMN IF NOT EXISTS reference_no TEXT;

CREATE TABLE IF NOT EXISTS reference_counters (
    tenant_id UUID NOT NULL, population VARCHAR(16) NOT NULL,
    last_seq BIGINT NOT NULL DEFAULT 0, PRIMARY KEY (tenant_id, population)
);

WITH classified AS (
    SELECT u.id, u.tenant_id, u.created_at,
        CASE
          WHEN EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id
                       WHERE ur.user_id = u.id AND r.name = 'FARMER') THEN 'FARMER'
          WHEN EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id
                       WHERE ur.user_id = u.id AND r.name IN
                       ('OFFICE_USER','EXTENSION_WORKER','ADMIN','SUPER_ADMIN','OWNER')) THEN 'STAFF'
          ELSE NULL
        END AS population
    FROM users u
    WHERE u.reference_no IS NULL
),
numbered AS (
    SELECT id, tenant_id, population,
        ROW_NUMBER() OVER (PARTITION BY tenant_id, population
                           ORDER BY created_at, id) AS seq
    FROM classified WHERE population IS NOT NULL
)
UPDATE users u
SET reference_no = t.code || '-'
                   || CASE n.population WHEN 'FARMER' THEN 'FRM' ELSE 'STF' END
                   || '-' || lpad(n.seq::text, 6, '0')
FROM numbered n JOIN tenants t ON t.id = n.tenant_id
WHERE u.id = n.id;

-- Seed counters. Population + seq parse from the fixed 2nd/3rd '-'-segments (code has no '-').
INSERT INTO reference_counters (tenant_id, population, last_seq)
SELECT tenant_id,
       CASE split_part(reference_no, '-', 2) WHEN 'FRM' THEN 'FARMER' ELSE 'STAFF' END,
       MAX(split_part(reference_no, '-', 3)::bigint)
FROM users WHERE reference_no IS NOT NULL
GROUP BY tenant_id, 2
ON CONFLICT (tenant_id, population) DO UPDATE SET last_seq = EXCLUDED.last_seq;

CREATE UNIQUE INDEX IF NOT EXISTS ux_users_tenant_reference_no
    ON users (tenant_id, reference_no) WHERE reference_no IS NOT NULL;
```

## Components

Reference-number side:

- **`ReferenceCounterRepository`** — one method: `allocateNext(tenantId, population): Long`
  backed by the upsert-returning query above.
- **`ReferenceNumberService`** — turns (tenant, roles) into a formatted reference number
  or `null` (guests): derives population from the role set, looks up the tenant `code`,
  allocates the next sequence, and formats `<code>-<prefix>-<lpad seq>`. Single
  responsibility.
- **`RegisterUserUseCase`** — calls the service after user + role assignment, sets
  `reference_no` on the user within the transaction.
- **Prefix/population mapping** lives in one place (a small enum or object) so it is not
  duplicated between the service and the migration.

Tenant side (prerequisite):

- **`tenants.code`** column + V22 migration/backfill (above).
- **`Tenant` model / `TenantEntity` / adapter** carry `code`.
- **`CreateTenantRequest`** gains an optional `code` (validated `^[A-Z0-9]{2,6}$`); when
  omitted, `TenantService` derives the default from the slug (same rule as the backfill)
  and ensures uniqueness. Code is not editable after creation (out of scope), matching the
  immutability requirement.
- Tenant read responses expose `code`.

## API surface (read-only)

Add `referenceNo` to the outward responses; it is never accepted on any create/update
request (server-owned):

- `User` domain model + `UserEntity` + `UserRepositoryAdapter` mappings
- `AdminUserResponse` (admin directory row)
- `UserDetailResponse` (edit view)
- `CurrentUserResponse` (the caller's own profile)

## Immutability

`reference_no` is set only in the creation path. No update path (profile edit, role
reconciliation, status change) reads or writes it. Enforced by omission and covered by a
test asserting an edit leaves it unchanged, including when a role is added.

## Error handling & edge cases

- **Guest-only users** — no number; `reference_no` stays `NULL`; responses serialize it
  as `null`.
- **Allocation failure** — part of the registration transaction, so a failure rolls the
  whole signup back; no partial user without a number (for non-guests).
- **Roles change after creation** — the prefix is *not* re-derived; the original number
  stands (documented behavior: prefix reflects population at creation).
- **> 999,999 in one tenant/population** — number grows to 7+ digits; still valid and
  unique (padding is a minimum width).
- **Uniqueness** — guaranteed by the per-(tenant,population) counter and defended by the
  partial unique index.

## Testing

- **Unit** — population derivation (`{FARMER}`→FARMER, `{EXTENSION_WORKER}`→STAFF,
  `{FARMER, ADMIN}`→FARMER, `{GUEST}`→null); format helper (`code-prefix-` + 6-wide
  zero-pad → `FX-FRM-000123`); tenant-code default derivation from slug + collision
  suffixing.
- **Concurrency** — two simultaneous allocations for the same (tenant, population) return
  distinct, consecutive numbers.
- **Registration** — a new farmer gets `FX-FRM-…`, a new office/extension/admin user gets
  `FX-STF-…`, a guest gets `NULL`.
- **Tenant code** — create-tenant with an explicit `code` uses it; without one, derives a
  unique default; duplicate code is rejected.
- **Immutability** — editing a user (including adding a role) leaves `reference_no`
  unchanged.
- **Backfill** — assigns unique per-(tenant,population) numbers in signup order and seeds
  the counter to the max (verified against a seeded dataset).

## Implementation sequencing (two plans)

This design ships as **two sequential implementation plans** — the tenant code is a hard
prerequisite of the reference numbers (which embed it), so it lands and stabilizes first.

**Plan 1 — Tenant code.** `tenants.code` column + V22 migration/backfill (unique,
immutable, slug-derived default); `Tenant` model / entity / adapter; `CreateTenantRequest`
optional `code` with slug-derived default + uniqueness in `TenantService`; expose `code`
on tenant read responses; tests. Ships and merges independently — no user-facing reference
numbers yet, so it's safe on its own.

**Plan 2 — Reference numbers.** Depends on Plan 1. `users.reference_no` + `reference_counters`
+ V23 migration/backfill; `ReferenceCounterRepository`; `ReferenceNumberService` (population
derivation + tenant-code lookup + format); wire into `RegisterUserUseCase`; add `referenceNo`
to `User`/`UserEntity`/adapter, `AdminUserResponse`, `UserDetailResponse`, `CurrentUserResponse`;
immutability guard; tests.

Each plan gets its own implementation-plan document and is built/verified before the next.

## Out of scope

- The existing manual `office_user_profiles.employee_code` (hand-typed HR text) is **not**
  touched by this change. Removing it, if desired, is a separate cleanup.
- No per-tenant custom prefixes — `FRM` / `STF` are fixed platform-wide.
