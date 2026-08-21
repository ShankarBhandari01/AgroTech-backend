# Universal Notification System — design & implementation plan

Status: **proposal**. Nothing here is built. Written 2026-08-07 against commit `f6454ee`.

Trigger use case: an admin creates an `EXTENSION_WORKER` or `OFFICE_USER` and today has to read the
credentials out over the phone. This document designs the general delivery system, then shows that
case flowing through it — and argues that the credentials should never be the thing delivered.

---

## 0. Verification log

Everything the brief asserted, checked against the code. Two things were wrong and one omission
changes the design materially.

| Brief claim | Verdict | Evidence |
|---|---|---|
| Kotlin 2.0, Spring Boot 3.3.2, WebFlux, coroutines | Confirmed | `build.gradle.kts` |
| R2DBC Postgres, Redisson 4.6.1, Flyway at V26 | Confirmed for committed migrations — but **V26 is not the head**. `V27__tenant_pending_status.sql` (self-service org sign-up) is sitting untracked in the working tree, so this plan takes **V28**. Re-check before writing it. There is no `V1__`; `spring.flyway.baseline-on-migrate: true`, `baseline-version: "1"` (schema inherited from the Nest/Drizzle era) |
| WebSocket is the only notification channel | Confirmed | `infra/websocket/AppNotificationWebSocketHandler.kt`, `RealtimeNotificationPublisher.kt` |
| No email or SMS provider wired | Confirmed | no `spring-boot-starter-mail`, no provider SDK in `build.gradle.kts`; nothing in `application.yml` |
| Redis queue precedent exists | Confirmed, with caveats — see §5 | `infra/queue/RedissonMlTaskQueue.kt`, `PredictionQueueConsumer.kt` |
| `users.email` nullable, `users.phone` NOT NULL | Confirmed at the model layer (`email: String? = null`, `phone: String`) — **but see below** | `modules/auth/data/entity/UserEntity.kt`, `domain/model/User.kt` |
| `RegisterUserUseCase` hashes with BCrypt | Confirmed | `RegisterUserUseCase.kt:56,89` |
| `PasswordUtils` in `core/utils/CommonUtils.kt` | Confirmed | — |
| Admin password reset at `PATCH /admin-dashboard/users/{id}/password`, revokes sessions | Confirmed | `UsersApi.kt:98`, `UsersServiceImpl.resetUserPassword` at `UsersService.kt:481`. Full path is `/api/v1/admin-dashboard/...` (`spring.webflux.base-path: /api/v1`) |
| `AuditLogService.recordLog` works | Confirmed, called from `AuditLogWebFilter`, `AuthServiceImpl`, `AuthController` | — |
| resilience4j used for external calls | Confirmed; the house pattern is `@CircuitBreaker` + `@Retry` + `@Bulkhead` annotations plus `timeLimiterRegistry.timeLimiter(name).executeSuspendFunction { ... }` | `infra/ml/impl/FastApiMlClientImpl.kt`, `infra/weather/impl/ExternalWeatherApiClientImpl.kt` |
| One e2-medium VM, compose behind nginx, secrets only in `/opt/agri/.env` | Confirmed | `docker-compose.prod.yml`, `.env.prod.example` |

### Things the brief got wrong

**1. "A password is generated for them" — not in this backend.** There is no password generator
anywhere in Kotlin. `PasswordUtils` has `hashPassword` and `verifyPassword` only. Generation lives
in the **frontend**:

```ts
// agri-ews/src/lib/utils/password.ts
export function generateRandomPassword(length = 12): string {
  password += PASSWORD_CHARSET.charAt(Math.floor(Math.random() * PASSWORD_CHARSET.length));
```

Called from `agri-ews/src/app/dashboard/users/components/UserComposer.tsx:112` and
`src/components/admin-dashboard/farmers/add-farmers/add-farmer.modal.tsx:126,278`. The admin's
browser generates it, the admin sees it, the admin POSTs it as `RegisterUserRequest.password`.

Two consequences. First, **the admin always knows the credential** — that is the status quo, not a
side effect of adding email. Second, `Math.random()` is V8's xorshift128+, not a CSPRNG; its
internal state is recoverable from a small number of outputs. If we were going to keep mailing
generated passwords, this would have to be fixed first regardless. The invite-token design in §6
deletes this function instead.

**2. "`email` is nullable so a user may have no email" — true of the column, not reachable through
the API.** `RegisterUserRequest.email` is `@field:NotBlank @field:Email` (`RegisterUserRequest.kt:22`),
so every user created through `POST /auth/register` or `POST /admin-dashboard/users` has one.

More decisively: **login is keyed on email only.**

```kotlin
// AuthServiceImpl.login
val user = userRepository.authenticateUser(tenantUuid, request.email)
```

backed by `V3__authenticate_user_function.sql`, which does `WHERE u.tenant_id = ? AND u.email = ?`.
`LoginRequest` has no phone field. **A user with a null email cannot authenticate at all**, by any
route. So "deliver credentials to a user with no email" is not a real scenario today — such a user
has nothing to log into. It still needs an answer (legacy/imported rows, and phone-login is a
plausible future), and §6 gives one, but it should not drive the phase-1 design.

### Things the brief omitted that do change the design

**3. `tenant_settings` already has the notification preference columns, and nothing reads them.**

`sms_alerts_enabled`, `email_digest_enabled`, `critical_push_enabled`, `weekly_report_enabled`,
`cc_alert_emails`, `support_email`, `timezone` — all present in `TenantSettingsEntity`, all mapped
through `TenantSettingsRepositoryAdapter`, all writable via `UpdateTenantSettingsRequest`, and all
consumed by **zero** lines of behaviour. The tenant-level preference store is already built and
already has an admin UI. §4 reuses it rather than adding a table.

**4. `@EventListener` on a `suspend fun` is supported, and is already fire-and-forget.** Verified in
`spring-context-6.1.11` sources, `ApplicationListenerMethodAdapter`:

```java
if (KotlinDetector.isSuspendingFunction(this.method)) {
    return CoroutinesUtils.invokeSuspendingFunction(this.method, bean, args);
}
// ... handleResult() -> new ReactiveResultHandler().subscribeToPublisher(result)
```

Three consequences that the delivery-guarantee argument in §5 rests on:

- a suspend listener does **not** block the publisher — Spring subscribes and returns;
- it therefore runs **outside** the publisher's transaction, in undefined order, possibly before
  commit;
- an exception inside it is swallowed into a log line by `handleAsyncError`.

`PredictionEventListener.handlePredictionCompleted` is already living with all three.

**5. `@TransactionalEventListener` does not work with R2DBC.** It binds to
`TransactionSynchronizationManager`, which is thread-local. Reactive transactions carry their state
in the Reactor context instead. The `AFTER_COMMIT` phase will simply never fire. This removes the
obvious answer to "publish only after commit" and forces the pattern in §2.

**6. No frontend base URL is configured in the backend.** Only `app.cors.allowed-origins` exists.
An invite link needs a real, environment-specific `app.frontend-base-url`.

**7. The frontend has no `/activate` route.** `agri-ews/src/app/` has `login`, `register`,
`dashboard`. The invite flow needs one new page.

**8. Redis in production has no AOF.** `redis:7-alpine` started with no config file uses the
compiled-in RDB defaults (`save 3600 1 / 300 100 / 60 10000`), `appendonly no`. A crash can lose up
to 60 seconds of writes. Relevant to §5.

**9. The WebSocket sink is lossy by construction.** `Sinks.many().multicast().onBackpressureBuffer()`
with `sink.tryEmitNext(payload)` whose `EmitResult` is discarded. A failed emit is silently dropped;
a slow subscriber grows an unbounded buffer. WebSocket is a *best-effort* channel and must never be
the only channel for something that matters.

**10. The frontend's WebSocket contract is looser than it looks — good news.**
`NotificationPopover.tsx` dispatches on the `status` string and reads `data.result.*`. So
`status = <event type>` and `result = <payload map>` is already the de-facto generic envelope. No
breaking change is needed to absorb `NotificationPayload` into the universal design.

---

## 1. Scope

**In scope (the general system):** one dispatcher, one channel abstraction, three channels
(WebSocket, email, SMS), a durable outbox with retry, and the credential-delivery flow that
motivated it.

**Explicit non-goals:** push notifications, in-app notification history persistence, digests and
batching, user-level preference UI, i18n, marketing/campaign sends, provider delivery-receipt
webhooks. §9 says when each becomes worth building.

**Guiding constraint:** one 3.9 GB VM shared by the JVM, Postgres, Redis and a FastAPI container,
no staging environment. Nothing here may introduce a broker, a second datastore, or a second
process.

---

## 2. The core abstraction

Four small files under `core/notifications/`, three adapters under `infra/notifications/`.

```
src/main/kotlin/com/farmerxential/agri/
  core/notifications/
    NotificationEvent.kt        sealed interface + the event types
    NotificationChannel.kt      the port: Recipient, RenderedMessage, NotificationChannel
    NotificationTemplates.kt    string interpolation, per event × channel
    NotificationDispatcher.kt   the @EventListener; resolves recipients, renders, writes outbox
  infra/notifications/
    WebSocketNotificationChannel.kt   adapter over the existing RealtimeNotificationPublisher
    EmailNotificationChannel.kt       Resend HTTP API via WebClient
    SmsNotificationChannel.kt         Termii HTTP API via WebClient
    LoggingNotificationChannel.kt     the only channel registered in dev/test
    outbox/  NotificationOutboxEntity.kt, NotificationOutboxR2dbcRepository.kt,
             NotificationOutboxService.kt, NotificationOutboxSweeper.kt
```

### The port

```kotlin
package com.farmerxential.agri.core.notifications

enum class NotificationChannelType { WEBSOCKET, EMAIL, SMS }

/**
 * A resolved destination. Built once by the dispatcher from the users row, so no channel
 * implementation ever touches a repository.
 *
 * userId == null means "fan out to these roles in this tenant" — only WEBSOCKET can honour that;
 * EMAIL and SMS return false from canDeliver for such a recipient.
 */
data class Recipient(
    val tenantId: UUID,
    val userId: UUID?,
    val email: String?,
    val phone: String?,
    val audienceRoles: List<String> = emptyList()
)

/** A rendered body for one channel. [subject] is meaningful only for EMAIL. */
data class RenderedMessage(
    val subject: String?,
    val body: String,
    /** WEBSOCKET only: becomes NotificationPayload.result, which the frontend already reads. */
    val data: Map<String, Any?> = emptyMap()
)

/**
 * One delivery transport. Implementations are stateless and MUST NOT touch the database — the
 * dispatcher owns recipient resolution and the outbox owns durability.
 *
 * [send] signals failure by THROWING. That is deliberate: the outbox distinguishes retryable from
 * terminal by exception type, and the repo's resilience4j @Retry/@CircuitBreaker annotations are
 * already driven by exceptions rather than return values.
 */
interface NotificationChannel {
    val type: NotificationChannelType

    /** Can this recipient physically be reached on this channel? No I/O; a field check. */
    fun canDeliver(recipient: Recipient): Boolean

    /** @return an opaque provider message id when the provider gives one, else null. */
    suspend fun send(recipient: Recipient, message: RenderedMessage): String?
}

/** Retryable — network, 5xx, throttling. The outbox will back off and try again. */
class TransientDeliveryException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/** Terminal — malformed address, hard bounce, 4xx that a retry cannot fix. Goes straight to FAILED. */
class PermanentDeliveryException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
```

Spring injects `List<NotificationChannel>` and the dispatcher indexes it by `type`. Adding a
provider is one `@Component`; removing one is deleting a file. No factory, no registry class.

### Absorbing the existing WebSocket publisher

`RealtimeNotificationPublisher` becomes one implementation among three. It is **not modified** —
`PredictionEventListener` keeps calling `broadcastStatus` directly and keeps working.

```kotlin
package com.farmerxential.agri.infra.notifications

@Component
class WebSocketNotificationChannel(
    private val publisher: RealtimeNotificationPublisher
) : NotificationChannel {
    override val type = NotificationChannelType.WEBSOCKET

    // Best-effort by construction: the sink drops when nobody is connected, and tryEmitNext's
    // result is discarded upstream. Always "deliverable", never guaranteed — which is exactly
    // why WEBSOCKET is never the only channel for a credential (see §4).
    override fun canDeliver(recipient: Recipient) = true

    override suspend fun send(recipient: Recipient, message: RenderedMessage): String? {
        publisher.broadcastStatus(
            NotificationPayload(
                status   = message.data["eventType"] as? String ?: "NOTIFICATION",
                jobId    = message.data["correlationId"] as? String ?: "",
                tenantId = recipient.tenantId.toString(),
                taskType = "NOTIFICATION",
                result   = message.data + mapOf("title" to message.subject, "body" to message.body),
                audienceRoles = recipient.audienceRoles.ifEmpty { null }
            )
        )
        return null
    }
}
```

The `status`/`result` mapping matches what `NotificationPopover.tsx` already parses, so this is
additive on the frontend. **Position: do not rename `jobId` → `correlationId` or drop `taskType`.**
Those names are ML-shaped and ugly, but they are a live wire-contract with the dashboard; renaming
them buys nothing a user can see and costs a coordinated two-repo deploy. Revisit only if the
notification payload grows a second incompatible shape.

---

## 3. Event model

### Shape

Sealed interface, not enum-plus-map. Each event carries exactly the fields its templates need, so
the compiler catches a template referencing a field the event does not have — which an
`Map<String, Any>` payload would surface as a blank space in a live SMS.

```kotlin
package com.farmerxential.agri.core.notifications

sealed interface NotificationEvent {
    val tenantId: UUID
    /** Stable per logical notification. Becomes the outbox UNIQUE key; see §5 idempotency. */
    val dedupeKey: String
}

/** An admin created a staff account. Carries the RAW activation token — see §5 on outbox exposure. */
data class UserInvited(
    override val tenantId: UUID,
    val userId: UUID,
    val firstName: String,
    val activationToken: String,
    val expiresAt: Instant,
    val organizationName: String,
    override val dedupeKey: String = "user-invited:$userId:${expiresAt.epochSecond}"
) : NotificationEvent

/** An admin triggered a password reset for another user. Phase 2. */
data class PasswordResetRequested(
    override val tenantId: UUID,
    val userId: UUID,
    val firstName: String,
    val resetToken: String,
    val expiresAt: Instant,
    override val dedupeKey: String = "password-reset:$userId:${expiresAt.epochSecond}"
) : NotificationEvent

/** Existing prediction lifecycle, migrated in phase 3 — NOT phase 1. */
data class PredictionComplete(
    override val tenantId: UUID,
    val jobId: String,
    val farmerName: String,
    val riskScorePercent: Double,
    override val dedupeKey: String = "prediction:$jobId"
) : NotificationEvent

/** Alert raised for a region. Phase 3. */
data class AlertRaised(
    override val tenantId: UUID,
    val alertId: UUID,
    val severity: String,
    val title: String,
    val regionName: String?,
    override val dedupeKey: String = "alert:$alertId"
) : NotificationEvent
```

### How events are raised

| Option | Verdict |
|---|---|
| Direct call from the service into a `NotificationService` | **Rejected.** Couples `RegisterUserUseCase` to delivery. Worse: `execute` is `@Transactional`, so an inline SMTP/HTTP call would hold an R2DBC connection from a 50-connection pool for the duration of a third-party round trip. |
| Spring `ApplicationEventPublisher` | **Chosen.** Already the house pattern (`PredictionQueueConsumer` → `PredictionEvents`). Zero new dependencies, listener is a plain bean, trivially unit-testable by calling the listener directly. |
| A custom domain-event bus, or Redis pub/sub | **Rejected.** One JVM, one instance. There is nothing to fan out to and no ordering problem to solve. Pure ceremony. |

### The transaction problem, and the fix

`RegisterUserUseCase.execute` is `@Transactional`. Publishing from inside it is wrong in two ways:
a rollback after publish sends an invite for a user that does not exist, and the (suspend, detached)
listener may read the `users` row before it commits.

`@TransactionalEventListener(phase = AFTER_COMMIT)` is the textbook fix and **does not work here** —
see §0 finding 5. So:

> **Rule: publish `NotificationEvent`s from the caller of the transactional method, never from
> inside it.** For the trigger use case that means `UsersServiceImpl.createUser` publishes after
> `registerUserUseCase.execute(...)` returns, not `execute` itself.

Verify before implementing whether `UsersServiceImpl.createUser` is itself annotated
`@Transactional` — if it is, move the publish up to `UsersController.createUser`. This is a
one-line placement decision with correctness consequences; get it right and leave a comment saying
why, because the "obvious" `@TransactionalEventListener` refactor will be proposed by the next
person who reads it.

The dispatcher listener itself should be a **non-suspend** `@EventListener` that does one thing:
write outbox rows and hand off. Keeping it non-suspend means it runs synchronously on the
publisher's thread, so `createUser` cannot return before the outbox row exists — which is what makes
the delivery status in the API response (§8) truthful. The row write is a single indexed INSERT.

---

## 4. Channel selection and preferences

### Matrix

| Event | WebSocket | Email | SMS | Notes |
|---|---|---|---|---|
| `UserInvited` | no | **yes** | fallback only | The recipient is not connected — they have never logged in. |
| `PasswordResetRequested` | no | **yes** | fallback only | Same. |
| `PredictionComplete` | **yes** | no | no | Transient dashboard state. Email would be noise. |
| `AlertRaised` (severity ≥ high) | **yes** | yes, if `email_digest_enabled` | yes, if `sms_alerts_enabled` | The only event where tenant toggles apply. |
| `FarmerPendingReview` (existing) | **yes** | no | no | Unchanged; stays on the current direct-publish path. |

"fallback only" means: send SMS **only** if the user has no email. Not both. A duplicate invite over
two channels doubles the leak surface and costs money.

### Where preferences live

**Tenant level: reuse `tenant_settings`.** The columns exist, are admin-editable, and are currently
inert (§0 finding 3). No migration, no new table.

**Critical rule, and it is a rule not a default:** transactional notifications
(`UserInvited`, `PasswordResetRequested`) are **not** gated on any preference. A tenant admin who
unchecks "SMS alerts" must not silently break account activation for their whole organisation. Only
advisory notifications (`AlertRaised`, future digests) consult the toggles. Encode this in the event
type, not in a config flag:

```kotlin
/** Advisory notifications honour tenant_settings toggles. Transactional ones never do. */
val NotificationEvent.isTransactional: Boolean
    get() = this is UserInvited || this is PasswordResetRequested
```

`email_digest_enabled` is a poor name for "may we send email at all" — it reads like a weekly digest
switch. Do not rename the column (it is on a live admin form). Document the reinterpretation in the
migration comment and in the settings UI copy.

**User level: do not build a `user_notification_preferences` table in phase 1.** There is no UI for
it, no requirement, and every phase-1 event is unsuppressable by design. Build it when the first
genuinely optional notification ships — that is the trigger, and it is a clean additive migration
when it arrives.

### Degradation when a channel cannot deliver

| Situation | Behaviour |
|---|---|
| User has email | Email only. |
| User has no email, has phone | SMS, with a shortened body. |
| Neither, or all channels `canDeliver == false` | Outbox row written directly as `FAILED` with `last_error = "NO_CHANNEL"`. Surfaced to the admin (§8) so they know to fall back to reading the activation code out. Never silently dropped. |
| Provider disabled (no API key) | The channel bean is not registered at all (`@ConditionalOnProperty`), so `canDeliver` never runs — the row lands `FAILED`/`NO_CHANNEL`, which is honest. Do **not** mark it `SENT`. |

---

## 5. Delivery guarantees

This is the part worth arguing.

### The options

| Approach | Survives restart? | Retry state? | Answers "did it send?" | New moving parts |
|---|---|---|---|---|
| Fire-and-forget (today's `@EventListener` + suspend) | **No** | No | No | 0 |
| Redisson `RBlockingQueue` (the house precedent) | **No** — see below | Only if hand-rolled | No | 1 consumer loop |
| Postgres outbox + sweeper | Yes | Yes, in columns | Yes | 1 table, 1 `@Scheduled` |
| Outbox + Redis queue | Yes | Yes | Yes | 1 table, 1 queue, 1 consumer |

### Why the existing Redis queue is not enough

`RedissonMlTaskQueue` is `RBlockingQueue.poll(timeout)`. That is **destructive read with no
acknowledgement**: the moment the consumer pops a job it is gone from Redis. If the process dies
between `poll` and completion — which is exactly what a deploy does — the job vanishes with no
record it existed. `PredictionQueueConsumer` accepts that because a lost prediction is
re-triggerable and nobody is blocked on it.

On top of that, production Redis has no AOF (§0 finding 8), so a Redis crash loses up to 60 seconds
of enqueues too.

For an ML job: acceptable. For "the credential that lets a person log in": not acceptable. The
failure is invisible and the person is simply locked out with nobody knowing why.

If the queue were fixed with `RReliableTopic` or a processing-list + ack pattern, we would be
hand-building durability and retry state on a store with weaker persistence than the database that
is *already in the same transaction as the user row*. That is strictly worse.

### Position: build the outbox. It is not over-engineering here.

Not "because scale". Because:

1. **It is free correctness at the write.** The `users` INSERT and the "notification pending" INSERT
   go to the same Postgres in the same transaction. Anything else is a distributed commit between
   Postgres and Redis/SMTP with no coordinator.
2. **The restart window is real, not theoretical.** There is one instance and no staging. Every
   deploy restarts it, and deploys happen during working hours while admins create users.
3. **It is the only place `attempts` and `last_error` can live** — which is the whole of §8. Without
   it, "did the invite send?" is unanswerable, and that question is the actual product requirement.
4. **It is not more code than the alternative.** A table plus one `@Scheduled` sweeper (~120 lines,
   and both `MediaCleanupJob` and `FieldRetentionJob` are working templates for exactly this). The
   Redis path needs a consumer loop too, plus its own retry bookkeeping.

**Corollary — and this is the lazy half: build the outbox and NOT a queue.** The sweeper *is* the
consumer. Do not add a Redis queue for notifications.

Where I am uncertain: a 15-second polling sweeper is latency-bound and row-churn-bound above roughly
1 message/second sustained. The evidence that settles it is the outbox insert rate over a week after
launch. If it crosses that, the upgrade is `LISTEN/NOTIFY` or feeding the existing Redis queue *from*
the outbox — both additive, neither requiring a redesign.

### Sync-first, sweeper-as-safety-net

Polling alone means every invite is up to 15 seconds late, and the admin's screen cannot tell them
what happened. So:

1. Dispatcher writes the outbox row `PENDING` (inside/alongside the creating transaction).
2. **After** the transaction, attempt delivery immediately and inline. Common case: sub-second, and
   the API response can report the real outcome.
3. Anything the inline attempt did not resolve — process died, transient failure, backoff pending —
   is picked up by the sweeper.

### State machine

```
PENDING ──(claim)──> SENDING ──ok──> SENT        (row deleted after 7 days)
                        │
                        ├──TransientDeliveryException──> PENDING, attempts++, next_attempt_at = backoff
                        │                                 (attempts >= 5 ──> FAILED)
                        └──PermanentDeliveryException──> FAILED
```

- Backoff: `30s * 2^(attempts-1)` → 30s, 1m, 2m, 4m, 8m. Five attempts, ~15 minutes total. Beyond
  that a human needs to know, not a retry.
- **Reclaim:** rows stuck in `SENDING` for more than 2 minutes are returned to `PENDING`. These are
  exactly the ambiguous ones — the process died after calling the provider but before recording the
  result. **Position: retry them and accept a possible duplicate.** A duplicate invite email is
  confusing; a never-sent invite is a person who cannot work. The asymmetry is not close.

### Idempotency

Three layers, and the honest claim is *reduced* duplicates, not zero.

| Layer | Mechanism | Stops |
|---|---|---|
| Event | `dedupe_key` `UNIQUE` on the outbox, insert with `ON CONFLICT DO NOTHING` | A double-clicked "create user" or a retried POST producing two invites |
| Row | `PENDING → SENDING` is a conditional `UPDATE ... WHERE status = 'PENDING'` returning affected rows; only the winner sends | Sweeper racing the inline attempt |
| Provider | `provider_message_id` recorded on success | Nothing by itself, but it makes "did the provider really take it?" answerable |

The unclosable gap: the provider accepted the message and the acknowledgement was lost. No amount of
application code fixes that; it needs provider-side idempotency keys, which Termii does not offer
and Resend does. **Position: at-least-once, capped at 5 attempts.** For SMS a duplicate costs about
₦3. For email, nothing. Both are cheaper than a lockout.

### Migration sketch — V28

```sql
-- V28__notifications.sql
--
-- Two tables, one concern: get a credential to a new staff member without an admin reading it out.
--
-- notification_outbox exists because the notification and the users row it is about must be
-- created atomically. A Redis queue cannot participate in that transaction, and prod Redis runs
-- RDB-only (no AOF), so an enqueue can outlive a crash by up to 60s of lost writes. Postgres is
-- already in the transaction; using it costs one table and one sweeper.

CREATE TABLE IF NOT EXISTS notification_outbox (
    id                UUID PRIMARY KEY,
    tenant_id         UUID        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    -- Nullable: a WEBSOCKET fan-out targets roles, not a person.
    user_id           UUID        REFERENCES users (id) ON DELETE CASCADE,
    event_type        TEXT        NOT NULL,   -- UserInvited, PasswordResetRequested, ...
    channel           TEXT        NOT NULL,   -- EMAIL | SMS | WEBSOCKET
    -- Rendered at dispatch, not at send. Re-rendering on retry could produce a DIFFERENT activation
    -- link from the one the first attempt may already have delivered.
    destination       TEXT,                   -- email address or E.164 phone; NULL for websocket
    subject           TEXT,
    body              TEXT        NOT NULL,
    payload           JSONB,                  -- websocket `result` map

    status            TEXT        NOT NULL DEFAULT 'PENDING',  -- PENDING|SENDING|SENT|FAILED
    attempts          SMALLINT    NOT NULL DEFAULT 0,
    next_attempt_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_error        TEXT,
    provider_message_id TEXT,

    -- One logical notification, one row. Makes a double-submitted "create user" idempotent at the
    -- database rather than in a check-then-act race in application code.
    dedupe_key        TEXT        NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uq_notification_outbox_dedupe UNIQUE (dedupe_key, channel)
);

-- The sweeper's only query: due work, oldest first. Partial index so SENT rows (the overwhelming
-- majority within minutes) are not in it at all.
CREATE INDEX IF NOT EXISTS idx_notification_outbox_due
    ON notification_outbox (next_attempt_at)
    WHERE status IN ('PENDING', 'SENDING');

-- The admin "what failed?" view.
CREATE INDEX IF NOT EXISTS idx_notification_outbox_tenant_status
    ON notification_outbox (tenant_id, status, created_at DESC);


-- Single-use, time-limited activation / reset tokens. See docs/plans/NOTIFICATIONS_PLAN.md §6 for why
-- this exists instead of mailing the generated password.
CREATE TABLE IF NOT EXISTS user_invite_tokens (
    id           UUID PRIMARY KEY,
    tenant_id    UUID        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    user_id      UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    -- SHA-256 of the raw token, never the token. A database dump must not be a set of live
    -- credentials. Unique so lookup is by hash — the raw value is never used as a search term.
    token_hash   TEXT        NOT NULL UNIQUE,
    purpose      TEXT        NOT NULL,   -- ACTIVATION | PASSWORD_RESET
    expires_at   TIMESTAMPTZ NOT NULL,
    used_at      TIMESTAMPTZ,
    created_by   UUID        REFERENCES users (id) ON DELETE SET NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- "Is there a live token for this user?" — drives the admin's Resend button and invalidating
-- older tokens when a new one is minted.
CREATE INDEX IF NOT EXISTS idx_user_invite_tokens_user
    ON user_invite_tokens (user_id, purpose) WHERE used_at IS NULL;
```

**Known exposure, stated plainly:** an unsent `UserInvited` outbox row contains the activation link,
and therefore a live token, in `body`. Mitigations: rows are deleted on success by the retention
sweep, `FAILED` rows are swept at token expiry (72h), and the token is single-use and useless once
consumed. The alternative — storing only event parameters and re-minting the token on each retry —
is *worse*: it would invalidate a link the first attempt may already have delivered. Do not put the
outbox body in application logs.

---

## 6. The credentials question

### The obvious implementation, evaluated honestly

Email or SMS the generated plaintext password.

| Risk | Detail |
|---|---|
| **Irreversible persistence** | The body lands in the provider's dashboard (Resend and SendGrid both retain and display message bodies), the recipient's mailbox indefinitely, and every device that IMAP-syncs it. There is no recall. Every other risk in this table has a mitigation; this one does not. |
| **SMS is plaintext end to end** | Unencrypted over the carrier; Nigerian aggregators show delivered bodies in their web console; Android and iOS back SMS up to Google/iCloud by default. |
| **Wrong recipient** | `users.phone` is free text, `NOT NULL`, and **verified nowhere in this codebase**. One transposed digit sends working credentials, branded with the tenant name, to a stranger. |
| **Admin knowledge** | Today the admin generates and sees it. That makes every `user_activity_logs` row for that user repudiable — "the admin could have logged in as me" is a complete defence. Removing admin knowledge of the credential is what makes the existing audit log mean anything. |
| **Weak entropy** | `Math.random()`, not `crypto.getRandomValues`. Would have to be fixed anyway. |
| **NDPR / GDPR** | NDPR 2019 and the NDPA 2023 require appropriate technical measures; GDPR Art. 32 likewise. A plaintext credential sitting in a third-party processor's message log is a processing activity you cannot unwind, and if that processor is breached it is a reportable incident. Not fatal on its own — but it is precisely the item a security questionnaire asks about by name. |

### The steelman for sending it anyway

Worth stating properly rather than waving away:

- It is genuinely the cheapest thing that works. Zero new tables, zero endpoints, zero frontend work.
- It works over SMS without a link. Extension workers in rural Nigeria may be on feature phones or
  metered data where opening a browser link is a real obstacle; "your password is X" is not.
- The admin already sees the password, so it changes no threat model that is not already true.

The second point is the only strong one, and it is the reason §6's fallback matters.

### Recommendation

> **Build the single-use, time-limited activation token. The admin never sets and never sees a
> password.**

The decisive argument is not the risk table — it is that **the token flow strictly dominates**. It
does everything the password flow does, including the "read it out over the phone" escape hatch,
with a much smaller blast radius:

| | Password in a message | Activation token |
|---|---|---|
| Admin can read it out verbally | yes | **yes** — the code is single-use and expires in 72h |
| Sent to the wrong number | attacker gets a durable account | attacker gets a 72h single-use link the real user's first login invalidates |
| Lives in a provider log | forever, and is the live credential | 72h, and is dead once used |
| Admin can impersonate later | **yes** | no |
| User picks their own password | no | yes |

There is no scenario where mailing the password is safer, and one operationally important scenario
(no email, phone only) where the token is *equally* workable via a code read out by the admin.

### Flow

1. Admin creates the user with **no password field**. `users.password_hash` is `NOT NULL`, so store
   an unusable sentinel: `PasswordUtils.hashPassword(Base64(SecureRandom(32)))`. Nothing can ever
   match it, so `AuthServiceImpl.login`'s `passwordEncoder.matches(...)` correctly fails until
   activation. Keep the existing `password` field on `RegisterUserRequest` as optional for backwards
   compatibility, but stop sending it from the frontend.
2. Mint 32 bytes from `SecureRandom`, Base64-url encoded (43 chars). Persist **only**
   `SHA-256(token)`. TTL 72 hours. Invalidate any earlier unused ACTIVATION token for that user.
3. Publish `UserInvited` (from the caller of the transactional method — §3).
4. Dispatcher renders `${app.frontend-base-url}/activate?token=<raw>` and writes the outbox row.
5. User opens the link, sets a password, is redirected to `/login`. Token marked `used_at`.

```kotlin
package com.farmerxential.agri.modules.auth.invite

interface InviteTokenService {
    /** Mints a token, persists only its hash, invalidates prior unused tokens of the same purpose. */
    suspend fun issue(tenantId: UUID, userId: UUID, purpose: InvitePurpose, createdBy: UUID?): IssuedInvite

    /** Constant-work lookup by hash. Returns null for unknown, expired, or already-used tokens. */
    suspend fun peek(rawToken: String): InviteTokenView?

    /** Sets the password, marks the token used, revokes existing sessions. Single transaction. */
    suspend fun consume(rawToken: String, newPassword: String): UUID
}

enum class InvitePurpose { ACTIVATION, PASSWORD_RESET }

data class IssuedInvite(val rawToken: String, val expiresAt: Instant)
data class InviteTokenView(val userId: UUID, val tenantId: UUID, val firstName: String, val purpose: InvitePurpose)
```

Two public endpoints on `AuthApi` / `AuthController`:

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/auth/activate/{token}` | Validate and return `firstName` + `organizationName` so the page can say "Welcome, Musa". Nothing sensitive. |
| `POST` | `/auth/activate` | `{ token, newPassword }` → set hash, mark used, revoke sessions. |

Both need three registrations that are easy to forget:
- `SecurityConfig.securityWebFilterChain` `permitAll` list (currently `"/auth/login", "/auth/register", "/auth/refresh", "/auth/logout", "/health", "/ml/health"`) — everything else is `.authenticated()`.
- `RateLimitingWebFilter.AUTH_PATHS` (matched with `path.endsWith(...)`) so activation gets the tight
  10/min IP bucket rather than the 100/min default. Activation is a token-guessing surface.
- An audit log entry on consume (`action = "ACCOUNT_ACTIVATED"`), reusing `AuditLogService.recordLog`.

### Cost to build

| Item | Estimate |
|---|---|
| `V28` migration (`user_invite_tokens` half) | ~25 lines SQL |
| `InviteTokenService` + port + entity + R2DBC repo + adapter | ~150 LOC |
| 2 public endpoints + SecurityConfig + rate-limit path + audit call | ~60 LOC |
| Make `RegisterUserRequest.password` optional, sentinel hash | ~10 LOC |
| Backend tests (mint/expire/reuse/consume) | ~120 LOC |
| **Backend subtotal** | **~1.5–2 dev-days** |
| Frontend `/activate` page (validate token → set password → redirect) | ~150 LOC, 1 page, 2 API calls |
| Frontend: delete `generateRandomPassword`, remove the password field from `UserComposer` + `add-farmer.modal`, add a "Resend invite" button | net **deletion** of ~80 LOC |
| **Frontend subtotal** | **~0.5–1 day** |
| **Total** | **~2.5–3 dev-days**, one-time |

Against an unrecallable live credential in a stranger's inbox, that is cheap. It also deletes code.

### Fallback for a user with no email

Recall from §0 that this is currently unreachable — `RegisterUserRequest.email` is `@NotBlank` and
login is email-only, so a user with no email has nothing to log into. But the column allows null and
phone-login is plausible, so:

1. **SMS the same link.** A 43-char token yields roughly a 90-character URL — two SMS segments,
   about ₦8. Fine.
2. **Neither channel works:** the row lands `FAILED` / `NO_CHANNEL`, the admin sees it in the UI, and
   reads the activation code out over the phone. This needs **zero extra code** and is safe precisely
   because a single-use 72h code is not a password.

**Deliberately not building: a short numeric activation code.** An 8-digit code would make the SMS
one segment and be easier to dictate, but it is a second token format, a second validation path, and
a brute-force surface needing its own attempt limiter. Build it when a real user reports the link is
unusable on their handset — not before.

### Also apply this to the existing password reset

`PATCH /admin-dashboard/users/{id}/password` currently takes a plaintext `newPassword` chosen by the
admin, which has the same impersonation problem. It becomes "send a reset link" using the same table
with `purpose = PASSWORD_RESET` and the same `consume` path. Phase 2 — it reuses everything and is
maybe half a day once phase 1 lands.

---

## 7. Templating

**Position: string interpolation in a Kotlin object. No templating engine.**

Four templates in phase 1 (`UserInvited` × {email, sms}, `PasswordResetRequested` × {email, sms}).
Adding Thymeleaf or Mustache buys a resource-loading path, a startup cost, a new dependency and a
new test surface, for zero benefit at that size. The sealed event hierarchy already gives compile-time
safety over the fields, which is the actual thing a template engine is usually bought for.

```kotlin
package com.farmerxential.agri.core.notifications

@Component
class NotificationTemplates(
    @Value("\${app.frontend-base-url}") private val frontendBaseUrl: String
) {
    fun render(event: NotificationEvent, channel: NotificationChannelType): RenderedMessage? =
        when (event) {
            is UserInvited -> when (channel) {
                EMAIL -> RenderedMessage(
                    subject = "Your ${event.organizationName} account is ready",
                    body = """
                        Hi ${event.firstName},

                        An account has been created for you on ${event.organizationName}.
                        Set your password here (the link expires in 72 hours):

                        ${activationLink(event.activationToken)}

                        If you were not expecting this, ignore this message.
                    """.trimIndent()
                )
                // 160-char budget. Shortened deliberately: two segments doubles the cost per invite.
                SMS -> RenderedMessage(
                    subject = null,
                    body = "${event.organizationName}: set your password ${activationLink(event.activationToken)} (expires in 72h)"
                )
                WEBSOCKET -> null   // nobody to receive it; they have never logged in
            }
            // ...
        }

    private fun activationLink(token: String) = "$frontendBaseUrl/activate?token=$token"
}
```

Returning `null` for a channel that makes no sense for an event is how the dispatcher decides what
*not* to write. That is simpler than a separate routing table and keeps the decision next to the copy.

**Locale: not in phase 1, and not even as a parameter.** The original instinct was to keep a
`locale` field on `Recipient` "for free". Rejected on reflection — an unused field on a data class is
still something someone has to reason about, and adding it later is a one-line diff. Nigeria realistically
means Hausa/Yoruba/Igbo eventually; build it when a tenant asks.

**Plain text only, no HTML part.** Plain text has better inbox placement from an unwarmed sending
domain, and there is nothing here that needs layout. Add HTML when someone asks for a logo.

**Revisit the engine decision when:** more than ~10 templates, or a non-engineer needs to edit copy,
or a second locale ships. Any one of those, not all three.

---

## 8. Provider choice

### Email

| Option | Rough cost | Trade-offs |
|---|---|---|
| Gmail / Workspace SMTP | free, ~2000/day | Trivial to set up; but relays from a GCE IP show as "via", app passwords are being deprecated, and it is not a transactional service. **Not suitable.** |
| AWS SES | ~$0.10 / 1000 | Cheapest at volume. Sandbox by default — production access is a support ticket taking days. Needs domain verification + DKIM. SMTP interface. |
| SendGrid | free 100/day, ~$20/mo for 50k | Mature, API or SMTP. Retains and displays message bodies in the dashboard — a mild con given §6. |
| **Resend** | free 3k/mo, $20/mo for 50k | API-first, domain verification is three DNS records, the send is a single `WebClient` POST. Free tier covers a pilot outright. |
| Postmark | ~$15/mo for 10k | Best transactional deliverability. Strict about anything resembling marketing. |

**Recommendation: Resend for phase 1.** The free tier covers the pilot, verification is three DNS
records, and the send is one HTTP call.

**Sub-decision: HTTP API, not SMTP** — and this matters more than the vendor:

- `JavaMailSender` is blocking; in WebFlux it would have to be pushed onto `boundedElastic` and
  wrapped, which is exactly the kind of thing that goes wrong quietly under load.
- An HTTP call drops straight into the existing `WebClient` + resilience4j pattern already used by
  `FastApiMlClientImpl` and `ExternalWeatherApiClientImpl`. Same annotations, same time-limiter,
  same config block.
- It returns a provider message id, which the outbox wants.
- **It adds zero Gradle dependencies.** No `spring-boot-starter-mail`.

If the organisation later insists on no third-party processor, SES over SMTP is the swap — it is one
new class implementing `NotificationChannel` and a config change. That is the abstraction earning
its keep.

### SMS (Nigeria)

| Provider | Approx cost/SMS | Trade-offs |
|---|---|---|
| **Termii** | ₦2.5–4 (~$0.002–0.003) | Nigeria-first. Handles sender-ID registration on your behalf. Explicit transactional/OTP routes. |
| Africa's Talking | ₦2.5–4 | Pan-African, solid API, good docs. Nigeria delivered via aggregators. |
| Twilio | ~$0.045 (₦60+) | 15–20× the price. Excellent observability. Alphanumeric sender IDs are poorly supported into Nigeria. |

**The Nigeria-specific thing that will actually bite you: DND.** MTN, Glo, Airtel and 9mobile block
promotional traffic to numbers registered on the NCC Do-Not-Disturb list — which is a large fraction
of Nigerian subscribers. Transactional/OTP routes bypass DND, cost more per message, and **require a
pre-registered sender ID**. Registration runs from days to weeks.

> **Schedule risk, name it now:** start sender-ID registration before writing any code. It is the
> long pole, and it is not an engineering task.

**Recommendation: Termii on the transactional route with a registered alphanumeric sender ID.**

Cost is not the constraint: onboarding 500 workers is 500 SMS ≈ ₦2,000 ≈ $1.30. Deliverability and
sender-ID approval are.

### Configuration and secrets

Secrets live only in `/opt/agri/.env` on the VM and never pass through CI — follow the existing
`SENTINEL_CLIENT_SECRET` pattern exactly (empty-string default in `application.yml`, real value in
`.env`, `env_file: .env` in `docker-compose.prod.yml`, placeholder in `.env.prod.example`).

```yaml
# application.yml
app:
  frontend-base-url: ${FRONTEND_BASE_URL:http://localhost:3000}

notifications:
  # Master kill switch. Default FALSE so a fresh clone, a test run, and local dev can never send a
  # real message. Prod .env sets it true. This is the single most important safety property here.
  enabled: ${NOTIFICATIONS_ENABLED:false}
  invite-token-ttl: ${NOTIFICATIONS_INVITE_TTL:72h}
  email:
    provider: ${NOTIFICATIONS_EMAIL_PROVIDER:log}   # log | resend
    api-url: ${RESEND_API_URL:https://api.resend.com/emails}
    api-key: ${RESEND_API_KEY:}
    from: ${NOTIFICATIONS_EMAIL_FROM:}
  sms:
    provider: ${NOTIFICATIONS_SMS_PROVIDER:log}     # log | termii
    api-url: ${TERMII_API_URL:https://api.ng.termii.com/api/sms/send}
    api-key: ${TERMII_API_KEY:}
    sender-id: ${TERMII_SENDER_ID:}
```

Each real channel is `@ConditionalOnProperty(name = "notifications.email.provider", havingValue = "resend")`,
so with no key configured the bean does not exist and nothing can accidentally send. A missing key
must never crash startup — it must degrade to `FAILED` / `NO_CHANNEL`, which is visible.

Add matching resilience4j instances alongside the existing ones:

```yaml
resilience4j:
  circuitbreaker: { instances: { resend-email: { base-config: default }, termii-sms: { base-config: default } } }
  retry:          { instances: { resend-email: { base-config: default }, termii-sms: { base-config: default } } }
  timelimiter:    { instances: { resend-email: { timeout-duration: 10s }, termii-sms: { timeout-duration: 10s } } }
```

Note the interaction: resilience4j `@Retry` (3 attempts, 500ms exponential) handles the *transient
blip within one send attempt*; the outbox handles *durable retry across restarts*. They compose —
one outbox attempt is up to three resilience4j tries. Do not raise resilience4j's `max-attempts`;
that is the outbox's job and the outbox is the one that survives a deploy.

---

## 9. Failure visibility

A silently dropped credential message is the failure mode that matters. Five layers, four of which
reuse machinery that already exists.

| Layer | Mechanism | New code |
|---|---|---|
| 1. Source of truth | `notification_outbox.status` / `attempts` / `last_error` | table only |
| 2. **Immediate feedback to the admin** | `POST /admin-dashboard/users` returns `inviteDelivery: { channel, status, detail }`. The sync-first send (§5) makes this truthful. **Highest-value item here** — the admin learns *on the screen where they created the user* whether to fall back to reading the code out. | ~15 LOC |
| 3. Admin query | `GET /admin-dashboard/notifications?status=FAILED` over the outbox | ~40 LOC |
| 4. Push on terminal failure | Publish a WebSocket notification with `audienceRoles = listOf("ADMIN","SUPER_ADMIN","OWNER")` — the exact pattern `FarmerPendingReviewEvent` already uses — plus `AuditLogService.recordLog(action = "NOTIFICATION_FAILED")` | ~20 LOC |
| 5. Metrics | Micrometer counters `notifications.sent{channel,event}` and `notifications.failed{channel,reason}`. The Prometheus registry is already wired and `/actuator/prometheus` is already exposed. | ~10 LOC |

Layer 2 is the one that actually solves the stated problem. Layers 3–5 answer "why did onboarding
stall last Tuesday".

---

## 10. Flow

```mermaid
flowchart TD
    A["Admin: POST /admin-dashboard/users"] --> B["UsersServiceImpl.createUser"]
    B --> C["RegisterUserUseCase.execute<br/>@Transactional: users + roles + profile<br/>password_hash = unusable sentinel"]
    C --> D["InviteTokenService.issue<br/>SecureRandom 32B, store SHA-256 only"]
    D --> E["publishEvent UserInvited<br/>AFTER the transaction returns"]
    E --> F["NotificationDispatcher<br/>non-suspend @EventListener"]

    F --> G["Resolve Recipient from users row"]
    G --> H{"Channel selection<br/>see section 4"}
    H -->|has email| I["EMAIL"]
    H -->|no email, has phone| J["SMS"]
    H -->|realtime events only| K["WEBSOCKET"]
    H -->|nothing reachable| L["outbox row FAILED / NO_CHANNEL"]

    I --> M["NotificationTemplates.render"]
    J --> M
    K --> M
    M --> N["INSERT notification_outbox status=PENDING<br/>ON CONFLICT dedupe_key DO NOTHING"]
    N --> O["Inline attempt: claim PENDING to SENDING"]

    O --> P["EmailNotificationChannel<br/>Resend via WebClient"]
    O --> Q["SmsNotificationChannel<br/>Termii via WebClient"]
    O --> R["WebSocketNotificationChannel<br/>RealtimeNotificationPublisher"]

    P --> S{"Outcome"}
    Q --> S
    R --> S
    S -->|ok| T["status=SENT, provider_message_id"]
    S -->|TransientDeliveryException| U["status=PENDING, attempts++<br/>next_attempt_at = 30s * 2^n"]
    S -->|PermanentDeliveryException| V["status=FAILED"]
    S -->|attempts >= 5| V

    U --> W["NotificationOutboxSweeper<br/>@Scheduled every 15s"]
    W --> O
    W -.->|"SENDING older than 2 min"| U

    L --> X["Admin visibility, section 9"]
    V --> X
    T --> Y["API response: inviteDelivery = SENT"]
    X --> Y
```

And the credential path itself:

```mermaid
sequenceDiagram
    participant Admin
    participant API as Kotlin API
    participant DB as Postgres
    participant Resend
    participant User
    participant FE as agri-ews

    Admin->>API: POST /admin-dashboard/users (no password field)
    API->>DB: INSERT users (unusable password_hash) + profile + roles
    API->>DB: INSERT user_invite_tokens (SHA-256 of raw token)
    API->>DB: INSERT notification_outbox (PENDING, body has the link)
    API->>Resend: POST /emails
    Resend-->>API: 200, message id
    API->>DB: UPDATE outbox SET status = SENT
    API-->>Admin: 201 + inviteDelivery {channel EMAIL, status SENT}
    Note over Admin: Admin never sees a password.<br/>On FAILED they read the 72h code out instead.

    Resend->>User: "Set your password" link
    User->>FE: GET /activate?token=...
    FE->>API: GET /auth/activate/{token}
    API-->>FE: firstName, organizationName
    User->>FE: chooses a password
    FE->>API: POST /auth/activate {token, newPassword}
    API->>DB: UPDATE users SET password_hash, UPDATE token SET used_at
    API->>DB: INSERT user_activity_logs (ACCOUNT_ACTIVATED)
    API-->>FE: 200
    FE->>User: redirect to /login
```

---

## 11. Phasing

### Phase 0 — start immediately, not code

| Task | Owner | Why first |
|---|---|---|
| Register the Termii sender ID for the transactional/DND-bypass route | ops | days-to-weeks lead time; the long pole |
| Verify the sending domain with Resend (3 DNS records) | ops | blocks any real email test |
| Decide and set `FRONTEND_BASE_URL` per environment | ops | the invite link is meaningless without it |

### Phase 1 — solves the trigger use case

1. `V28__notifications.sql` — both tables.
2. `core/notifications/` — the four files in §2.
3. `infra/notifications/` — `WebSocketNotificationChannel`, `EmailNotificationChannel`,
   `SmsNotificationChannel`, `LoggingNotificationChannel`, outbox repo + service + sweeper.
4. `UserInvited` only. No other event type.
5. `InviteTokenService` + the two public `/auth/activate` endpoints, plus `SecurityConfig` and
   `RateLimitingWebFilter` registrations.
6. `inviteDelivery` in the create-user response; `GET /admin-dashboard/notifications?status=FAILED`.
7. Frontend: `/activate` page; delete `generateRandomPassword` and the password field from
   `UserComposer` and `add-farmer.modal`; add a "Resend invite" button.

Rough size: **~700 LOC added backend, ~150 added / ~80 deleted frontend, 3–5 dev-days total**
including phase 0's DNS wrangling.

### Explicitly NOT building yet

| Deferred | Why | Trigger that changes the answer |
|---|---|---|
| `user_notification_preferences` table | No UI, no requirement, every phase-1 event is transactional and unsuppressable | The first genuinely optional notification |
| Templating engine | 4 templates | >10 templates, or a non-engineer edits copy |
| Locale / i18n, even as a field | One language in use | A tenant asks for Hausa |
| HTML email bodies | Plain text has better cold-domain inbox placement and nothing needs layout | Somebody asks for a logo |
| Separate dead-letter table | A `status` column does it | Probably never |
| Redis queue for notifications | The outbox sweeper *is* the consumer; adding a queue adds a second durability story with worse persistence | Sustained >1 msg/s |
| Short numeric activation code for SMS | Second token format, second validation path, own brute-force limiter | A real user reports the link is unusable on their handset |
| Push / FCM | No mobile app | A mobile app |
| Digests and batching | No digest events exist | `weekly_report_enabled` is actually wired to something |
| Provider delivery webhooks | The outbox already answers "did we hand it to the provider", which is the question being asked | Repeated "you said sent but it never arrived" |
| Migrating `PredictionEvents` onto the dispatcher | It works; churn with no user-visible gain | A prediction notification needs email |
| Replacing the admin password reset with a reset token | Reuses everything from phase 1 | **Phase 2 — do this next**, ~half a day |

---

## 12. Testing strategy

The single most important property: **it must be impossible to send a real message from a test or
from local dev.** `notifications.enabled` defaults to `false` and both provider properties default
to `log`, so the real channels' `@ConditionalOnProperty` beans do not exist unless someone
deliberately sets an API key. Belt and braces: the API keys only exist in `/opt/agri/.env`, which is
not in the repo and never passes through CI.

| Layer | Approach | Depends on |
|---|---|---|
| `NotificationTemplates` | Pure unit test, no Spring. Assert: SMS body ≤ 160 chars, link present and well-formed, **no password anywhere in any body** (a regression guard on §6). | nothing |
| Channel selection / degradation | Unit test the resolver with hand-built `Recipient`s: has-email, phone-only, neither. | nothing |
| Outbox state machine | The important one. Mock the repo, inject a `FakeChannel` that throws `TransientDeliveryException` N times then succeeds. Assert attempts, `next_attempt_at` progression, `FAILED` at 5, and reclaim of a stale `SENDING`. MockK is already a dependency. | mockk |
| `InviteTokenService` | Unit test: raw token never persisted, expired token rejected, used token rejected on second use, minting invalidates the prior unused token. | mockk |
| `EmailNotificationChannel` / `SmsNotificationChannel` HTTP shape | Follow the existing precedent in `FastApiMlClientTest` — a `mockk(relaxed = true)` `WebClient.Builder` and direct assertions on the fallback/exception-mapping paths. **Do not add a `MockWebServer` dependency for this**; the mapping logic (status code → Transient vs Permanent) is the part worth testing and it is testable directly. | mockk |
| Public activation endpoints | `WebTestClient`, following `WebTestClientIntegrationTest`. Assert unauthenticated access works (the `SecurityConfig` allowlist entry is easy to forget), and that a bad token is a 400/404 with no user enumeration in the message. | existing |
| End-to-end | `@SpringBootTest` with a `@TestConfiguration` providing a `RecordingNotificationChannel` bean; create a user, assert exactly one outbox row with the expected channel and body. | existing |

Not worth testing: that Resend and Termii work. That is what the phase-0 manual send-to-yourself is
for, once per environment.

---

## 13. Risks and things in the existing code that make this harder

| # | Issue | Impact | Mitigation |
|---|---|---|---|
| 1 | `@TransactionalEventListener` does not work with R2DBC (thread-local `TransactionSynchronizationManager` vs reactive `TransactionContext`) | The obvious "publish after commit" is unavailable | Publish from the caller of the `@Transactional` method. Leave a comment — the "obvious refactor" will be proposed again. |
| 2 | Suspend `@EventListener` runs detached and swallows exceptions (`ReactiveResultHandler` + `handleAsyncError`) | Anything relying on a suspend listener for durability is silently lossy | Dispatcher listener is **non-suspend**; durability lives in the outbox, not the listener. |
| 3 | `Sinks.many().multicast().onBackpressureBuffer()` + discarded `tryEmitNext` result; unbounded per-subscriber buffer | WebSocket delivery is best-effort and unbounded-memory under a slow client | Never the only channel for anything that matters. Bounding the buffer is a separate pre-existing fix. |
| 4 | `NotificationPayload` is ML-shaped (`jobId`, `taskType`) and `NotificationPopover.tsx` parses it | Renaming is a coordinated two-repo deploy | Map onto the existing fields (§2). Additive fields are safe; renames are not. |
| 5 | `users.password_hash` is `NOT NULL` | The invite flow has no password to store at creation | Unusable sentinel hash of 32 random bytes. |
| 6 | `RegisterUserUseCase` has its own `BCryptPasswordEncoder` instance separate from `PasswordUtils`, and `AuthServiceImpl` a third | Three encoders, same defaults today — a config drift in one would be a silent auth break | Route the activation path through `PasswordUtils` and note the duplication; consolidating is a separate, small cleanup. |
| 7 | No `app.frontend-base-url` anywhere in the backend | The invite link cannot be built | New property, per-environment. |
| 8 | `RateLimitingWebFilter.AUTH_PATHS` uses `endsWith` over a `setOf` | A new public path silently inherits the loose 100/min bucket | Add `/auth/activate` explicitly. Token guessing needs the tight bucket. |
| 9 | `SecurityConfig` is a small `permitAll` allowlist with `.anyExchange().authenticated()` | A forgotten entry makes activation return 401 and looks like a token bug | Covered by an integration test that hits the endpoint unauthenticated. |
| 10 | Login is email-only (`authenticate_user(tenant, email)`); `LoginRequest` has no phone | A phone-only user cannot log in at all, so SMS-only onboarding is currently a dead end | Out of scope, but it means the "no email" branch is theoretical today. Flagged because a future phone-login feature interacts directly with §6. |
| 11 | `users.phone` is free text with no verification anywhere | An invite SMS can go to a stranger | The token's 72h single-use TTL is the mitigation. Phone verification is a separate feature. |
| 12 | Prod Redis is `redis:7-alpine` with no config: RDB defaults, no AOF | Up to 60s of writes lost on crash | Reinforces "durable notification state lives in Postgres". No change needed. |
| 13 | No `mem_limit` on the `app` service in `docker-compose.prod.yml`, and `MaxRAMPercentage=75.0` | With no container limit the JVM sizes its heap against the host's 3.9 GB (~2.9 GB max heap) while Postgres, Redis and the ML container share the box | Pre-existing and out of scope for this plan, but adjacent: adding an HTTP client is small, and this is the reason not to add an SMTP thread pool. Worth a separate ticket. |
| 14 | `Math.random()` password generation in `agri-ews` | Predictable credentials | Deleted by phase 1. If phase 1 slips, fix it to `crypto.getRandomValues` in the meantime. |
| 15 | Termii sender-ID registration lead time | Blocks the SMS channel, not the email one | Phase 0. Email-only is a complete phase 1 given finding 10. |

### Where I am uncertain, and what would settle it

| Uncertainty | What settles it |
|---|---|
| Whether the 15s polling sweeper is fast/cheap enough | Outbox insert rate over the first week. Above ~1/s sustained, move to `LISTEN/NOTIFY`. |
| Whether extension workers can actually use a browser link on their handsets | Ten real onboardings. If links fail, build the numeric code (§6). |
| Whether Resend's free tier survives the pilot | 3k/mo. Count expected onboardings; SES is the cheap swap and the abstraction makes it one class. |
| Whether `UsersServiceImpl.createUser` is itself `@Transactional` | Read it before implementing §3's publish placement. This one is a 30-second check with correctness consequences. |
