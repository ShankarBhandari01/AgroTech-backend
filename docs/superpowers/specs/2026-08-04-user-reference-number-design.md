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

### Tenant component — QUEUED, decision needed

Tenants already have a `slug` (`NOT NULL`, `^[a-z0-9-]+$`, e.g. `farmerxential-org`, used
by `findBySlug`). Two ways to derive the leading segment:

| Option | Example | Trade-off |
|--------|---------|-----------|
| **A. New short `tenant.code`** *(recommend)* | `FX-FRM-000123` | Add a 2–5 char uppercase code on `tenants` (unique, set at creation, defaulted from the slug). Keeps IDs genuinely memorable. Costs one column + a backfill for existing tenants. |
| B. Uppercased `slug` as-is | `FARMERXENTIAL-ORG-FRM-000123` | Zero new schema, but long slugs defeat the "memorable" goal and make the numeric part hard to read. |

Recommendation: **A** — a dedicated short tenant code, defaulted from the slug at tenant
creation and editable by an admin, since memorability is the whole point. This adds a
small amount of tenant-side work (column + backfill + expose on tenant create/edit) that
must be resolved before the reference-number work can format IDs.
- Zero-padded to a **minimum** width of 6 digits (capacity 999,999 before it grows to 7
  digits; padding is a minimum, never a truncation).
- **Unique within a tenant** — the same string may recur across tenants (per-tenant
  sequence). Enforced by `UNIQUE (tenant_id, reference_no)`.
- **Immutable** — assigned once at user creation, never changed by any edit or role
  change.

## Data model

One column on `users` (role-agnostic home; keeping it on `users` — not a role profile
table — means it survives any role change):

```sql
users.reference_no   TEXT   -- "FX-FRM-000123" / "FX-STF-000045"; NULL for guests
UNIQUE (tenant_id, reference_no)   -- partial index WHERE reference_no IS NOT NULL
```

> **Format-dependent details** — the concrete stored string and the backfill's
> sequence-parsing (`substring(...)` below) assume the layout `<TENANT>-<PREFIX>-<seq>`
> and are finalized once the tenant-component decision (A vs B above) lands. The
> generation mechanism, counter table, and per-(tenant,population) uniqueness are
> **unaffected** — the tenant segment is presentation only; the sequence is already
> per tenant.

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

**Existing users (backfill migration, V22)** — classify each user by their current roles,
number them per `(tenant, population)` ordered by `created_at, id`, format, and write
`reference_no`; then seed `reference_counters` to the max sequence handed out per
`(tenant, population)`. Only fills `NULL`s, so it is safe to re-run.

Backfill sketch:

```sql
ALTER TABLE users ADD COLUMN IF NOT EXISTS reference_no TEXT;

CREATE TABLE IF NOT EXISTS reference_counters (...);   -- as above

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
SET reference_no = CASE n.population WHEN 'FARMER' THEN 'FRM-' ELSE 'STF-' END
                   || lpad(n.seq::text, 6, '0')
FROM numbered n WHERE u.id = n.id;

INSERT INTO reference_counters (tenant_id, population, last_seq)
SELECT tenant_id,
       CASE WHEN reference_no LIKE 'FRM-%' THEN 'FARMER' ELSE 'STAFF' END,
       MAX(substring(reference_no FROM 5)::bigint)
FROM users WHERE reference_no IS NOT NULL
GROUP BY tenant_id, 2
ON CONFLICT (tenant_id, population) DO UPDATE SET last_seq = EXCLUDED.last_seq;

CREATE UNIQUE INDEX IF NOT EXISTS ux_users_tenant_reference_no
    ON users (tenant_id, reference_no) WHERE reference_no IS NOT NULL;
```

## Components

- **`ReferenceCounterRepository`** — one method: `allocateNext(tenantId, population): Long`
  backed by the upsert-returning query above.
- **`ReferenceNumberService`** — derives population from a role set, calls
  `allocateNext`, and formats `<prefix>-<lpad seq>`. Single responsibility: turn
  (tenant, roles) into a formatted reference number, or `null` for guests.
- **`RegisterUserUseCase`** — calls the service after user + role assignment, sets
  `reference_no` on the user within the transaction.
- **Prefix/population mapping** lives in one place (a small enum or object) so it is not
  duplicated between the service and the migration.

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
  `{FARMER, ADMIN}`→FARMER, `{GUEST}`→null); format helper (prefix + 6-wide zero-pad).
- **Concurrency** — two simultaneous allocations for the same (tenant, population) return
  distinct, consecutive numbers.
- **Registration** — a new farmer gets `FRM-…`, a new office/extension/admin user gets
  `STF-…`, a guest gets `NULL`.
- **Immutability** — editing a user (including adding a role) leaves `reference_no`
  unchanged.
- **Backfill** — assigns unique per-(tenant,population) numbers in signup order and seeds
  the counter to the max (verified against a seeded dataset).

## Out of scope

- The existing manual `office_user_profiles.employee_code` (hand-typed HR text) is **not**
  touched by this change. Removing it, if desired, is a separate cleanup.
- No per-tenant custom prefixes — `FRM` / `STF` are fixed platform-wide.
