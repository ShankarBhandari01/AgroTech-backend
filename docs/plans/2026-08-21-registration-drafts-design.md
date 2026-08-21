# Farmer registration drafts

**Status:** design, awaiting review
**Date:** 2026-08-21

## The problem

Registering a farmer is a long form. It carries the person (name, email, phone, address, state,
LGA, profile picture), the farmer profile (NIN, gender, date of birth, household size, dependents,
education, income band, support, market access, distance to market) and a `farms[]` array where
every plot has a region, size, tenure, crops, a drawn polygon and a photo.

A staff member part-way through that has no way to stop. Closing the tab, following up a missing
NIN, or a phone that dies loses everything typed so far. The only escape today is to submit
something incomplete and edit it later — which puts an unverified half-record into the farmer list,
the dashboard counts and the prediction queue.

Drafts fix that: save what exists, come back, finish it, submit once.

## Decisions taken

| Decision | Choice | Rationale |
| --- | --- | --- |
| Who gets drafts | Authenticated staff only (`POST /admin-dashboard/users`) | There is always a user and a tenant to key on. Public `/auth/register` has no principal and is one screen, not a long form |
| Save trigger | Debounced autosave, plus save on navigate-away | The interruptions worth designing for (crash, dead battery, closed lid) are exactly the ones that never reach a "Save" button |
| Lifetime | 30 days from last edit, then auto-delete | Long enough for a real follow-up, short enough that abandoned records and their photos do not accumulate |
| Scope | Many drafts per user, private to their creator | A field worker starts several registrations a day. A half-entered record holds someone's NIN and phone before anyone verified it, so it is not tenant-wide reading material |
| Storage | One table, payload as opaque `jsonb` | The draft is a snapshot of a form, not an entity. Nothing else in the system may read it |
| Validation on save | None | A draft is incomplete by definition. Validation happens once, at submit, where it already does |

## Rejected: half-filled real rows

The obvious alternative is a `status = 'DRAFT'` row in `users` + `farmer_profiles` + `farms`,
completed in place. It is rejected.

`users` has `NOT NULL` on the identity columns and unique indexes on email and phone within a
tenant. A draft would have to defeat both — and a draft holding `musa@example.com` would then block
the real registration of that address. `reference_no` is allocated inside the registration
transaction (`ReferenceNumberService.generate`), so a draft either burns numbers that never become
users or leaves the column null against its own constraint.

Worse is the read side. Every existing query over `users`, `farmer_profiles` and `farms` would need
a `WHERE status <> 'DRAFT'` added, and one miss puts a phantom farmer into a dashboard count, a
ranked farmer list, an export, or `FarmerPredictionQueue`. That is a permanent tax on the whole
users module, paid for ever, to avoid one table.

Client-side-only storage (IndexedDB) was also considered and rejected as the primary store: it dies
with a cleared cache, cannot follow a staff member from the office laptop to a field phone, and is
not actually client-side anyway — the photos were uploaded to the server the moment they were
selected.

## Data model

`V45__registration_drafts.sql`.

```sql
CREATE TABLE registration_drafts (
    id           UUID PRIMARY KEY,
    tenant_id    UUID        NOT NULL,
    created_by   UUID        NOT NULL,
    payload      JSONB       NOT NULL,
    media_keys   TEXT[]      NOT NULL DEFAULT '{}',
    current_step SMALLINT    NOT NULL DEFAULT 0,
    version      INT         NOT NULL DEFAULT 1,
    created_at   TIMESTAMP   NOT NULL DEFAULT now(),
    updated_at   TIMESTAMP   NOT NULL DEFAULT now(),
    expires_at   TIMESTAMP   NOT NULL
);

CREATE INDEX registration_drafts_owner ON registration_drafts (tenant_id, created_by, updated_at DESC);
CREATE INDEX registration_drafts_expiry ON registration_drafts (expires_at);
```

| Column | Why it exists |
| --- | --- |
| `payload` | The form as the client holds it. The server stores and returns it; it does not interpret it |
| `media_keys` | Extracted on write from two known paths. The one place the backend looks inside `payload`, and only so uploaded photos can outlive the 24h staging sweep |
| `current_step` | Resume lands on the step they left. Without it, "continue" means "start again and scroll" |
| `version` | Two tabs on one draft is detected, not guessed. See *Autosave protocol* |
| `expires_at` | `updated_at + 30 days`, rolled forward on every save. Shown to the user, not just used by the purge |

No `label` column. The list label is derived at read time — name as typed, else phone, else
"Untitled draft" — because a stored one drifts the moment the name is corrected.

**Where the code lives:** `modules/users/drafts/`, a sub-domain of `users` in the shape `farms`
already uses (`domain/{model,port,usecase}`, `data/{entity,repository}`, `controller/`, `dto/`).
Nesting it inside `users` is deliberate: a new top-level `drafts` module would add a
`users -> drafts` edge that `ArchitectureRulesTest` would reject until it was baselined.

## Tenant isolation and privacy

Two independent layers, because they defend against different mistakes.

Row-level security, following `V36`'s exact policy shape:

```sql
ALTER TABLE registration_drafts ENABLE ROW LEVEL SECURITY;
ALTER TABLE registration_drafts FORCE ROW LEVEL SECURITY;
CREATE POLICY registration_drafts_tenant_isolation ON registration_drafts
    USING (tenant_id = app_current_tenant() OR app_platform_scope())
    WITH CHECK (tenant_id = app_current_tenant() OR app_platform_scope());
```

That makes a cross-tenant read impossible regardless of application code. The platform-scope branch
exists for one caller only: the expiry purge, which by definition scans every tenant.

Privacy within a tenant is application-level: every read and write carries
`AND created_by = :currentUserId`. A draft belonging to another staff member returns `404`, not
`403` — a colleague's draft should not even be confirmed to exist.

Authorization reuses `Authz.FARMERS_CREATE`. If you may create a farmer, you may draft one; there
is no separate permission to grant, revoke, or forget to grant.

## API

New `RegistrationDraftApi` (+ `impl`) under `/admin-dashboard/registration-drafts`.

| Method | Path | Returns |
| --- | --- | --- |
| `POST` | `/` | `{ id, version, expiresAt }` — creates an empty draft, or one seeded with whatever the form already holds |
| `PUT` | `/{id}` | `{ version, updatedAt, expiresAt }` — autosave. Body: `{ payload, currentStep, version }` |
| `GET` | `/` | The list: `{ id, label, currentStep, updatedAt, expiresAt }`, newest first |
| `GET` | `/{id}` | `{ id, payload, currentStep, version, expiresAt }` — everything needed to rehydrate the form |
| `DELETE` | `/{id}` | `204` — discard |

`payload` is capped at 256 KB and rejected with `413` above it. It is user-supplied JSON stored
verbatim, so it needs a bound at the trust boundary; 256 KB is roughly a hundred times the largest
plausible form (photos are keys, not bytes).

## Autosave protocol

The client debounces at **2 seconds** of inactivity and also saves on step change and on
`visibilitychange`. The debounce is not cosmetic: the default rate limit is 100 requests / 60s per
user (`RateLimitingWebFilter`), and an undebounced keystroke-per-save would spend that budget and
start returning `429` on the rest of the application.

Conflict handling is a compare-and-set:

```sql
UPDATE registration_drafts
   SET payload = :payload, current_step = :step, media_keys = :keys,
       version = version + 1, updated_at = now(), expires_at = now() + interval '30 days'
 WHERE id = :id AND tenant_id = :tenant AND created_by = :user AND version = :version
```

Zero rows updated means one of: wrong tenant, wrong owner, deleted, or a stale version. The service
distinguishes the last case with a follow-up read and returns `409` carrying the server's current
`{ payload, version }`, so the client can say "this draft was changed in another tab" and offer the
newer copy. Silent last-write-wins is what loses work invisibly — the whole point of this feature is
that work does not vanish.

## Submit

No parallel creation path. `POST /admin-dashboard/users` takes an optional `?draftId=` query
parameter — a parameter rather than a field on `RegisterUserRequest`, because that DTO is shared
with public `/auth/register`, which has no drafts.

`RegisterUserUseCase.execute(request, tenantIdHeader, draftId)` deletes the draft inside its
existing `@Transactional` block. The farmer and the draft's disappearance commit together: no
window where the farmer exists and the draft still offers to create them again, and no window where
the draft is gone but registration then failed.

The delete is also the double-submit guard. A retried submit (impatient double-click, a client
retry after a timeout that actually succeeded) finds no draft for that id and returns
`409 Conflict — draft already submitted` instead of creating a second farmer. Registration is
otherwise trivially duplicable: the email/phone uniqueness check would catch it, but as a `400` that
reads like a data-entry error rather than what it is.

Submitting without `draftId` behaves exactly as today.

## Photos and the staging sweep

This is the one real interaction with existing behaviour. Photos are uploaded on select into
`uploaded_media` with `promoted = false`, and `MediaCleanupJob` deletes un-promoted rows and their
bytes after `STORAGE_STAGING_TTL_HOURS` (24h). A 30-day draft would come back with dead photo keys.

Add `retain_until TIMESTAMP NULL` to `uploaded_media` in the same migration, and one predicate to
the sweep query behind `findStagingOlderThan`:

```sql
WHERE promoted = false
  AND created_at < :cutoff
  AND (retain_until IS NULL OR retain_until < now())
```

On every draft save, the service calls `MediaService.retain(mediaKeys, draft.expiresAt)`. The photo
then lives exactly as long as the draft that references it, and becomes sweepable the moment the
draft is submitted, deleted or expires — no extra cleanup path, and abandoned uploads outside a
draft keep their 24h TTL untouched.

`retain_until` on the media row (rather than the sweep joining `registration_drafts`) keeps the
coupling in the right direction: `users -> media` is an edge that already exists in the
`ArchitectureRulesTest` baseline, and "this file is spoken for until X" is a fact about a file.
Making the media sweep read a users-owned table would be a new `media -> users` edge and a worse
dependency.

Promotion at submit is unchanged: `mediaService.promote(...)` already runs over the profile picture
and each farm photo, and a promoted row is exempt from the sweep regardless of `retain_until`.

## Expiry

A `@Scheduled` purge on the pattern `FieldRetentionJob` already uses — `JobLock` so only one of the
two app replicas runs it, `TenantContext.withPlatformScope` because scanning for expired drafts
across tenants is the entire job:

```
DELETE FROM registration_drafts WHERE expires_at < now()
```

Deleting the draft row is the whole job. Its photos are collected by the media sweep on the next
hourly pass, because nothing renews their `retain_until` any more.

Daily at 03:15, joining the existing purges (`notifications.retention-cron` at 03:30, inbox at
03:45) after the 02:15 database backup, so a deleted draft is already captured in a backup.

## Testing

| Test | Asserts |
| --- | --- |
| `RegistrationDraftServiceTest` (mocked port) | Version bump on save; `409` on stale version; media keys extracted from `profilePicture` and every `farms[].farmPhoto`, deduplicated, blanks dropped |
| `RegistrationDraftControllerTest` (`WebTestClient`) | User B gets `404` for user A's draft; oversized payload gets `413`; `GET /` lists only the caller's own |
| `RegisterUserUseCaseTest` | Submitting with a `draftId` deletes that draft; a second submit of the same id returns `409` and creates no second user |
| `RegistrationDraftSchemaTest` (migration, on real Postgres, using `MigrationTestSupport` as `ActivityLogSchemaTest` does) | The policy exists and is forced — and, one step beyond what that test asserts today, that a select under a different `app.tenant_id` actually returns zero rows |
| `MediaCleanupJobTest` | A key with `retain_until` in the future survives the sweep; the same key after that instant is deleted |

## Out of scope

Named deliberately, so nobody has to guess whether they were forgotten:

- **No draft version history.** The draft holds the current state; there is no undo across sessions.
- **No server-side partial validation.** No "70% complete" score, no per-step validation on save.
- **No sharing or handover** between staff members. Drafts are private to their creator.
- **No offline write queue.** Autosave needs the network; a field worker in a dead zone keeps their
  work in the browser until the tab is closed. If offline registration is wanted, that is a larger
  piece of work (a local store plus a sync/conflict model) and deserves its own design.
- **No drafts for public self-registration.**

## Frontend contract (`agri-ews`, separate repo)

Not buildable from this repo; listed so the backend contract is understood as sufficient for it:

1. Create a draft when the registration form is first dirtied — not on open, or every abandoned
   click produces one.
2. Debounce saves at 2s; save on step change and `visibilitychange`.
3. Show save state ("Saving…" / "Saved · just now") — an autosave the user cannot see is one they
   do not trust, and they will keep pressing Ctrl-S or re-typing.
4. A "Drafts (n)" entry point on the farmers screen: label, last edited, expires in n days, resume,
   discard-with-confirm.
5. On `409`, show the other-tab message and offer the server's copy. Never silently overwrite.
6. On submit, send `?draftId=`; on `409 already submitted`, navigate to the farmer rather than
   showing an error — the user's intent succeeded.

## Risks

| Risk | Mitigation |
| --- | --- |
| `payload` shape drifts as the form changes, and old drafts rehydrate wrong | The client tolerates unknown/missing fields (it already must, for partially-filled forms). A draft is at most 30 days old, so the window for drift is bounded |
| Autosave traffic eats the per-user rate limit | 2s debounce caps it at ~30/min against a 100/min budget. If the drafts endpoint ever needs its own bucket, `RateLimitingWebFilter` already supports per-path limits (see the map-tile bucket) |
| Media `retain_until` left set after a draft dies unexpectedly | The value is an instant, not a flag: it expires by itself and the file is swept. Nothing has to remember to clear it |
