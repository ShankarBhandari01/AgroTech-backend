# Notification Inbox — Design

**Date:** 2026-08-16
**Status:** Approved (design), pending implementation plan
**Scope:** Backend (Kotlin / Spring WebFlux) + frontend (`agri-ews`)
**Supersedes a non-goal of:** `docs/plans/NOTIFICATIONS_PLAN.md` §1, which listed "in-app
notification history persistence" as explicitly out of scope. This is that deferred half.

## Problem

There are two notification systems in this codebase and neither knows the other exists.

`NotificationDispatcher` renders a `NotificationEvent`, writes `notification_outbox`
rows and delivers them over email or SMS with retry and backoff. It is durable and it
works. It handles exactly two events, `UserInvited` and `PasswordResetRequested`, both
aimed at somebody who is not logged in.

`RealtimeNotificationPublisher.broadcastStatus` pushes ad-hoc `NotificationPayload`
objects into a WebSocket sink from five call sites in `PredictionEventListener`. It
touches neither the dispatcher nor the outbox. Nothing it sends is written down
anywhere, so a notification is delivered only to whoever happens to hold an open socket
at that instant. Close the tab and it never existed.

The consequence is visible in the product. `NotificationPopover.tsx` opens with three
hardcoded notifications — "Fall Armyworm Outbreak", "High Rainfall Expected",
"Intervention Completed" — because there is no endpoint to read real ones from. Anything
that does arrive over the socket lives in component `useState` and is gone on the next
navigation. The unread badge counts a list that resets when you change page.

## What this builds

A durable, per-user inbox, and one dispatch path that feeds it, the socket and the
outbox from the same event.

## 1. One event, three sinks

Every notification is a `NotificationEvent`. The dispatcher fans it out by kind:

| Sink | What it is | Durability |
|---|---|---|
| **inbox** (new) | one `notifications` row per recipient | the durable record |
| **realtime** | WebSocket push of that same row | best-effort |
| **email / SMS** | the existing `notification_outbox` | retried with backoff |

**Inbox writes deliberately do not go through the outbox.** The outbox exists for
external providers that fail transiently: it carries `attempts`, `next_attempt_at`,
`last_error`, `provider_message_id`, and a sweeper that reclaims rows stuck in
`SENDING`. The inbox is a local `INSERT` into the same database as the row the
notification is about. It either commits or it does not. Wrapping that in a retry state
machine would be ceremony around a transaction.

This also resolves something half-built. `NotificationChannelType.WEBSOCKET` exists and
`NotificationTemplates.render` has a `WEBSOCKET` branch, but no bean implements
`NotificationChannel` for it — so any event routed there today would be written to the
outbox as `FAILED / NO_CHANNEL`. Under this design `WEBSOCKET` stops being a delivery
channel nothing implements and becomes **the renderer for inbox rows**. The rendering
was already written; only its consumer was missing.

## 2. Data model

`V39__notification_inbox.sql`:

```sql
CREATE TABLE notifications (
    id          UUID PRIMARY KEY,
    tenant_id   UUID        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    user_id     UUID        NOT NULL REFERENCES users (id)   ON DELETE CASCADE,
    event_type  TEXT        NOT NULL,
    severity    TEXT        NOT NULL DEFAULT 'info',  -- info|success|warning|critical
    title       TEXT        NOT NULL,
    body        TEXT        NOT NULL,
    link        TEXT,                                  -- deep target, e.g. /dashboard/farmers?id=…
    payload     JSONB,
    read_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    dedupe_key  TEXT        NOT NULL,
    CONSTRAINT uq_notifications_dedupe UNIQUE (user_id, dedupe_key)
);
```

`user_id` is `NOT NULL`: this table is the fanned-out result, never the broadcast.

`severity` drives the popover's icon and colour. It is a column rather than something
derived from `event_type` on the client so that adding an event does not require a
frontend release to render it sensibly. Each `NotificationEvent` declares its own
severity as a property of the sealed type, so the mapping is exhaustive at compile time
rather than a `when` with an `else` branch that quietly renders new events as `info`:
`HighRiskFarmerDetected` and `AlertRaised` are `critical`, `FarmerPendingReview` and
`PredictionFailed` are `warning`, `PredictionCompleted` and `InterventionCompleted` are
`success`, `InterventionAssigned` is `info`.

`dedupe_key` is unique **per user**, not globally. The same logical event fans out to
many recipients, so a global unique key would let the first insert swallow the other
forty-nine. Per-user makes a redispatch idempotent without making a broadcast lossy.

Indexes:

```sql
CREATE INDEX idx_notifications_user_recent
    ON notifications (user_id, created_at DESC);

-- The badge's query. Partial, so read rows — the overwhelming majority over time —
-- are not in this index at all.
CREATE INDEX idx_notifications_user_unread
    ON notifications (user_id, created_at DESC)
    WHERE read_at IS NULL;
```

Row-level security follows V32's policy shape exactly (`tenant_id = nullif(
current_setting('app.tenant_id', true), '')::uuid`, `ENABLE` + `FORCE`). `tenant_id` is
`NOT NULL`, so the trap V32's comment describes — a NULL tenant making rows invisible to
everyone — cannot occur here.

### Why one row per recipient

The alternative considered was a single row per notification plus a
`notification_reads` join table. Rejected for three reasons:

1. **Reads are the hot path.** Every dashboard page load asks for the unread count. Fan-out
   makes that one indexed `COUNT`; read-receipts makes it a `NOT EXISTS` against a join.
2. **History must be immutable.** With read-receipts the audience is evaluated at read
   time, so promoting somebody to `ADMIN` tomorrow retroactively shows them every
   admin notification from last month — and demoting them silently deletes their history.
   Resolving the audience once, at dispatch, is the only version of this that is stable.
3. **Dismissal.** Per-user delete is a `DELETE`. With a shared row it needs a third state
   alongside read/unread.

The cost is write amplification bounded by users-per-tenant, which in this product is
tens, not millions.

## 3. Audience resolution

`UserDirectory` (in `contracts.identity`) can currently only resolve users by id. Fan-out
needs "every user holding role X in this tenant", so it gains:

```kotlin
suspend fun findByRolesInTenant(tenantId: UUID, roles: Collection<String>): List<UserBrief>
```

Implemented in `UserDirectoryService` over the `user_roles JOIN roles` pattern already
used five times in `UserR2dbcRepository`. An empty `roles` collection means every user in
the tenant — matching the existing `NotificationPayload.audienceRoles` convention, where
null or empty already means "everyone in the tenant".

## 4. Module placement

This is the one part the architecture rules make awkward, and it is worth writing down
rather than discovering during implementation.

- Rule 1: `platform` (the foundation) must not depend on a feature module.
- Rule 7: the foundation declares no endpoints and no tables.

The dispatcher lives in `platform/core/notifications`. The inbox owns a table and a REST
resource. Both rules cannot be satisfied by putting the inbox on either side, so it
splits across the seam that already exists for exactly this:

| Where | What |
|---|---|
| `contracts/notification/` | `NotificationInboxWriter` (interface) and `InboxEntry` (the record it takes). No table, no endpoint, no Spring. |
| `platform/core/notifications/` | `NotificationDispatcher` writes through that interface. It never names the implementation. |
| `app/modules/notifications/` | A normal feature module: implements the writer, owns the table, the adapter, the REST resource and the retention job. |

This is the same shape as `UserDirectory` and `TenantDirectory`, which is how the
`auth ↔ audit` and `auth ↔ tenant` cycles were broken. Spring wires the feature
implementation into the foundation interface at runtime; the compiler never sees the
edge.

New `NotificationEvent` subtypes live in `platform/core/notifications` alongside
`UserInvited` and `PasswordResetRequested` — Kotlin sealed hierarchies require it, and it
means a feature module dispatching an event depends only on `platform`, never on another
feature. This is what lets `interventions` produce notifications while keeping its
outbound module-edge set empty.

## 5. Realtime delivery

`RealtimeNotificationPublisher` gains:

```kotlin
fun publishToUser(userId: UUID, notification: InboxNotification)
```

`AppNotificationWebSocketHandler` already captures `userId` per session at connect
(`SessionCtx`), so per-user delivery is one more predicate beside the existing tenant and
audience-role filters. Transient prediction progress keeps using `broadcastStatus`
unchanged.

**The in-process `Sinks.many()` fan-out is not being fixed, and that is deliberate.** It
is single-instance: a user connected to replica B never sees an event published on
replica A. Today that is a lost notification. After this change it is a notification that
appears on their next page load, because the inbox is the record and the socket is only
an accelerator. The inbox converts a correctness bug into a latency one, which is what
makes deferring the Redis pub/sub fan-out defensible rather than negligent.

## 6. Producers

| Event | Inbox | Realtime | Email/SMS | Status |
|---|---|---|---|---|
| `FarmerPendingReview` | yes | yes | no | exists; currently ephemeral |
| `HighRiskFarmerDetected` | yes | yes | no | exists; currently ephemeral |
| `PredictionCompleted` / `PredictionFailed` | yes | yes | no | exists; currently ephemeral |
| `PredictionRunning` | **no** | yes | no | job progress is not history |
| `AlertRaised` (level ≥ high) | yes | yes | per tenant toggles | **new producer** |
| `InterventionAssigned` | yes | yes | no | **new producer** |
| `InterventionCompleted` | yes | yes | no | **new producer** |
| `UserInvited`, `PasswordResetRequested` | no | no | yes | unchanged — the recipient has no account to have an inbox in |

"Exists; currently ephemeral" in the table above means the *notification* exists today as
an ad-hoc `NotificationPayload` on the socket — not that a `NotificationEvent` subtype
exists for it. Only `UserInvited` and `PasswordResetRequested` are `NotificationEvent`s
today. Everything else in this table is a new subtype whose producer already exists and
is currently calling `broadcastStatus` directly.

`AlertRaised` is the only event that consults `tenant_settings`
(`sms_alerts_enabled`, `email_digest_enabled`). Per `NOTIFICATIONS_PLAN.md` §4, that rule
holds: advisory notifications honour the toggles, transactional ones never do. The
existing `NotificationEvent.isTransactional` extension is what encodes it, and it finally
has a case where it matters — until now every event was transactional, so the toggles have
never been read by anything.

## 7. API

```
GET    /notifications?unreadOnly=&page=&limit=   -> ApiResponse<PagedResponse<NotificationResponse>>
GET    /notifications/unread-count               -> ApiResponse<UnreadCountResponse>
PATCH  /notifications/{id}/read                  -> ApiResponse<NotificationResponse>
PATCH  /notifications/read-all                   -> ApiResponse<MarkedCountResponse>
DELETE /notifications/{id}                       -> ApiResponse<Nothing>
```

Scoped to the caller through `CurrentUser`, **not** through a `@PreAuthorize` permission:
every authenticated user has an inbox, and gating it on a permission no role grants would
lock everyone out (the same trap `Authz` documents for the sessions endpoints). Every
query filters on `user_id` in the `WHERE` clause as well as relying on RLS for the tenant,
so another user's row is a 404 rather than a leak.

`DELETE` returns the `ApiResponse` envelope rather than a bare 204, matching
`AuthApi.revokeAllOtherSessions` and the rest of this codebase — the frontend's response
interceptor reads `message` off every non-GET reply to raise a toast, and a 204 has no body
for it to read.

Paging follows the house convention: `page` is 1-based, `limit` defaults to 20 and is
clamped, response is `PagedResponse<T>`.

## 8. Retention

`NotificationRetentionJob` — a daily cron deleting rows older than 90 days regardless of
read state, running under `TenantContext.withPlatformScope` like the outbox sweeper and
the media cleanup job. 90 days makes the bell a real history rather than a session log
while keeping the table bounded on a 3.9 GB VM shared with Postgres, Redis and a FastAPI
container.

Unread rows are purged too. Keeping them forever means an abandoned account accumulates
rows nothing ever reclaims, and a 90-day-old unread notification is not something anyone
is still going to act on.

## 9. Frontend

- Delete the `initialNotifications` mock array from `NotificationPopover.tsx`.
- `useNotificationsQuery`, `useUnreadCountQuery`, and mutations for read / read-all /
  dismiss, following the existing `src/lib/queries` structure.
- Types in `src/types` mirroring the DTOs field for field, and the service methods typed
  rather than `any` — the reports-page bug came from exactly that gap.
- A WebSocket message invalidates the notifications query rather than mutating local
  state. The server is the source of truth; the socket only says "something changed".
- "View all notifications" gets a real `/dashboard/notifications` page instead of being a
  no-op button.
- Clicking a notification marks it read and navigates to its `link`.

## 10. Testing

| Area | Test |
|---|---|
| Fan-out | one event with a role audience resolves the audience once and inserts one row per recipient |
| Dedupe | dispatching the same event twice inserts one row per user, not two |
| Scoping | `markRead` on another user's notification id is a 404 and mutates nothing |
| Unread count | reflects only the caller's unread rows |
| Severity | persisted from the event, not re-derived on read |
| Retention | deletes rows older than 90 days and nothing newer |
| Transience | `PredictionRunning` publishes to the socket and writes no row |
| Toggles | `AlertRaised` respects `sms_alerts_enabled`; `UserInvited` ignores it |
| Migration | run against a throwaway database before it is considered done — as V38 was |

## 11. Phasing

Each phase is independently shippable and leaves the system working.

1. **Inbox core.** `V39`, the contracts interface, the feature module, the REST resource,
   the retention job, and the dispatcher writing to the inbox. Persist
   `FarmerPendingReview` and `HighRiskFarmerDetected` — the two the popover already
   listens for.
2. **New producers.** Prediction end-states, `AlertRaised`, `InterventionAssigned` /
   `InterventionCompleted`. Higher risk than phase 1 because these are new dispatch
   sites, not persistence of existing ones.
3. **Frontend.** Where the entire user-visible payoff is. Phases 1 and 2 change nothing
   anybody can see.

The implementation plan that follows this spec covers **phase 1 only**. Phases 2 and 3 get
their own plans: phase 2 is a list of independent producers that can land one at a time,
and phase 3 cannot be written honestly until phase 1's response shapes are real rather
than proposed.

## Out of scope

| Deferred | Why | Trigger that changes the answer |
|---|---|---|
| Redis pub/sub for cross-replica WebSocket fan-out | The inbox makes a missed push recoverable on next load | A second app replica, or a realtime-latency complaint |
| Per-user notification preferences | No UI, and every event here is either actionable or already tenant-gated | The first genuinely optional notification |
| Push / FCM | No mobile app | A mobile app |
| Grouping or digesting ("3 new farmers pending") | No volume evidence yet | A tenant reports the bell is unusable |
| An admin view of other users' inboxes | Nobody has asked, and it is a privacy decision, not a feature | An explicit support requirement |
| Migrating `UserInvited` / `PasswordResetRequested` to also write inbox rows | The recipient has no account yet | Never, by construction |
