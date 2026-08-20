# Consolidating notification delivery — analysis

**Date:** 2026-08-16
**Status:** Analysis. Nothing here is built.
**Question:** `NotificationChannelType` declares `WEBSOCKET`, but no `NotificationChannel`
implements it — realtime goes through a separate `RealtimeNotificationPublisher` instead. Should the
two collapse into one notification with channels underneath, and where does a Redis `RTopic` fit?

---

## 1. What is actually there

Three delivery paths exist today. Two share an entry point; the third does not.

```
NotificationEvent ──> NotificationDispatcher
                       ├─ writeInbox()      ─> InboxEntry per recipient ─> notifications table
                       │                       durable, no retry, no state machine
                       └─ selectChannels()  ─> outbox row per channel   ─> NotificationOutboxService
                                                                            .attempt() ─> NotificationChannel
                                                                            durable, claimed, retried,
                                                                            5 attempts, 30s..8m backoff

NotificationPayload ──> RealtimeNotificationPublisher.broadcastStatus()
                         └─ per-session sinks (AppNotificationWebSocketHandler)
                            ephemeral, fire-and-forget, no record
```

`NotificationChannel` has five implementations and **all five are EMAIL or SMS**:
`SmtpEmailChannel`, `EmailNotificationChannel`, `LoggingEmailChannel`, `SmsNotificationChannel`,
`LoggingSmsChannel`.

`WEBSOCKET` appears in four places and is load-bearing in none of them:

| Where | What it does |
|---|---|
| `NotificationChannelType.kt:3` | declared in the enum |
| `NotificationTemplates.kt:62,98` | renders a body for a channel nothing sends on |
| `NotificationDispatcher.kt:178` | maps to `destination = null` in a `when` that must be exhaustive |
| `Recipient.kt:10`, `RenderedMessage.kt:20` | KDoc describing behaviour that does not exist |

`NotificationDispatcher.selectChannels` never returns it. So `WEBSOCKET` is a vestigial enum case
whose only real function is forcing two `when` blocks to have a third branch.

**Callers:**

- `NotificationDispatcher` — `UsersServiceImpl` (invites), `PredictionEventListener`
- `RealtimeNotificationPublisher` — `PredictionEventListener` only

`PredictionEventListener` calls **both, for the same logical event**. That is the duplication.

## 2. The duplication, concretely

The clearest evidence is not structural, it is a bug that already happened.

The same notification declares its audience twice, in two unrelated types:

```kotlin
// NotificationPayload.audienceRoles      — the socket's copy
// NotificationEvent.inboxAudienceRoles   — the inbox's copy
```

Nothing links them. Keeping them in step is a human obligation, and it was not met: an audit of the
five broadcast sites found **three with no audience at all**, while their inbox counterparts were
restricted. Every authenticated socket in the tenant — FARMER logins included — received prediction
progress, failures and results for other farms. Each call site looked correct in isolation.

That is the argument for consolidation, and it is stronger than "the code is untidy": **two
declarations of the same fact will diverge, and the divergence is invisible per-site.**

Secondary evidence:

- Two message shapes carrying overlapping data. `NotificationPayload(status, jobId, tenantId,
  taskType, result, error, audienceRoles)` vs `InboxEntry(tenantId, userId, eventType, severity,
  title, body, link, payload, dedupeKey)`. `status`/`eventType`, `result`/`payload` and
  `audienceRoles`/(resolved recipients) are the same information in different clothes.
- `PredictionEventListener` builds both by hand at each site, so adding an event means remembering
  two constructions and two audience rules.
- `NotificationTemplates` renders a WEBSOCKET body that no consumer reads; the socket sends the raw
  `NotificationPayload` instead.

## 3. The tension that makes this non-trivial

The obvious move — "implement `NotificationChannel` for WEBSOCKET and delete the publisher" — does
not work as stated, because `NotificationChannel` is not an abstraction over *delivery*. It is an
abstraction over **an external provider that can fail transiently**. Everything about the pipeline
it sits in assumes that:

- `NotificationOutboxService.attempt` claims a row (`PENDING -> SENDING`), so exactly one sender
  owns it.
- Failure is signalled by **throwing**, and the type of exception decides retry vs terminal.
- `MAX_ATTEMPTS = 5` with exponential backoff, then `FAILED` for a human to see.
- `NotificationOutboxSweeper` reclaims rows stuck in `SENDING` after two minutes.
- Rows are purged at 7 days (`SENT`) and 30 days (`FAILED`).

None of that fits a WebSocket push. There is no provider, nothing to retry against — if nobody is
connected, retrying in 30 seconds is not more correct, it is just later. The design spec already
argued this for the inbox and the same argument applies here: **wrapping a local, best-effort
operation in a retry state machine is ceremony around something that either happens now or does
not.**

So "make WEBSOCKET a channel" is right about the *seam* and wrong about the *pipeline*. The seam
worth unifying is **one event, one audience, one set of sinks**. The pipeline worth keeping separate
is **durable-and-retried vs local-and-immediate**.

## 4. Options

### Option A — Unify the event; keep two sinks under one dispatcher (recommended)

Delete `NotificationPayload` and `RealtimeNotificationPublisher.broadcastStatus` as a *producer-
facing* API. Producers only ever construct a `NotificationEvent`. The dispatcher fans out:

```
NotificationEvent ──> NotificationDispatcher
                       ├─ inbox    (if event.writesToInbox)   ─> notifications table
                       ├─ realtime (if event.isRealtime)      ─> RealtimeSink, same resolved recipients
                       └─ outbox   (selectChannels)           ─> EMAIL / SMS, retried
```

The audience is declared **once**, on the event, and the same resolved recipient list feeds both the
inbox rows and the realtime push. `RealtimeNotificationPublisher` survives as an *internal* port the
dispatcher depends on (the transport seam RTopic later plugs into), not as something producers call.

- **Fixes:** the divergence in §2 structurally — there is one audience field and it cannot be
  forgotten at a call site, because the call site no longer declares one.
- **Keeps:** the outbox's retry semantics for the things that need them, untouched.
- **Cost:** `PredictionEventListener` gains three new `NotificationEvent` subtypes
  (`PredictionRunning`, `PredictionCompleted`, `PredictionFailed`) and loses its hand-built
  payloads. `NotificationPayload` becomes an internal wire DTO of the socket layer, produced *by*
  the realtime sink from the event, not by producers.
- **Frontend:** the socket's JSON shape can be preserved exactly, so no coordinated deploy is
  required. Worth doing on the first pass and changing separately if at all.
- **`WEBSOCKET` enum case:** delete it. Realtime stops being a "channel" and becomes a sink, which
  is what it always was. That removes the vestigial `when` branches and the template branch nothing
  reads.

### Option B — Make WEBSOCKET a real `NotificationChannel`

Implement `NotificationChannel` for WEBSOCKET, route it through the outbox like the others.

- **Fixes:** the same divergence, and gives realtime a durable record for free.
- **Breaks:** the outbox's meaning. A websocket row would be `SENT` when nobody was connected, or
  `FAILED` and retried 30 seconds later at an audience that may be entirely different by then. The
  `NO_CHANNEL` dead-letter path already had to be special-cased once for inbox-only events
  (commit `0607210`); this adds a second special case rather than removing the first.
- **Also:** it double-stores. The inbox already IS the durable record; an outbox row for the same
  message is a second copy with different retention (7 days vs 90) and different semantics.
- **Verdict:** rejected. It unifies the interface at the cost of making the interface mean two
  things.

### Option C — Full channel abstraction: inbox, realtime, email, SMS all `NotificationChannel`

Push the retry machinery down into the email/SMS channels themselves; the dispatcher just asks every
applicable channel to deliver.

- **Attraction:** genuinely one concept, and the outbox becomes an implementation detail of the two
  channels that need it rather than a stage in everyone's pipeline.
- **Cost:** substantial. `NotificationOutboxService`, the sweeper, the claim protocol and the
  dedupe key all currently live above the channel and would move inside two of them, or become a
  shared helper those two compose — which is most of the outbox rewritten for no user-visible gain.
- **Verdict:** the right shape if this were being written from scratch; not worth the churn now.
  Option A reaches the same producer-facing simplicity without touching the durability layer.

## 5. Where Redis `RTopic` fits

The RTopic work is **independent of the consolidation** and can land before or after — but the order
changes how much work it is.

The seam already exists. `AppNotificationWebSocketHandler.broadcastStatus` was deliberately split
from `deliverLocally` (commit `c966596`) so that cross-instance delivery is a change to the
publisher, not the fan-out:

```kotlin
// today
override fun broadcastStatus(payload) = deliverLocally(payload)

// with RTopic
override fun broadcastStatus(payload) = topic.publish(payload)
init { topic.addListener(...) { _, p -> deliverLocally(p) } }
```

Every instance, including the publishing one, then delivers through one path — no local-vs-remote
special case.

**If RTopic lands first:** ~20 lines, no new dependency (Redisson is already used by
`ReactiveRedisCache`, `RedissonMlTaskQueue` and presence). It publishes `NotificationPayload`, which
needs a codec — Redisson defaults to Kryo/JSON, and `result: Any?` is an untyped map, which is the
one wrinkle. Consolidation afterwards would then change what is published.

**If consolidation lands first:** the published object is whatever the realtime sink sends, decided
once. If §4 Option A also narrows `NotificationPayload` to a typed shape, the codec question
answers itself.

**Recommended order: consolidation, then RTopic.** Not because RTopic is hard, but because
publishing an untyped `Any?` across a process boundary is a decision worth making once, and the
consolidation is what determines the type.

**Unchanged either way:** the trigger. Cross-instance delivery is only *needed* when a second
replica exists (a second `server` line in `nginx/default.conf.template`, or removing
`container_name: agri-app`). Both files now carry a comment saying so. Building it earlier is
harmless if the VM is being resized anyway — but it fixes nothing that is currently broken, and the
thing that *was* broken (the shared sink dying nightly) is already fixed.

## 6. Recommended sequence

| # | Work | Size | Why now |
|---|---|---|---|
| 1 | Three `NotificationEvent` subtypes for the prediction lifecycle; `PredictionEventListener` dispatches only | ~1 day | Removes the dual-declaration that already leaked three times |
| 2 | Dispatcher gains a realtime sink beside the inbox sink; one resolved recipient list feeds both | ~half day | The actual consolidation |
| 3 | Delete `WEBSOCKET` from `NotificationChannelType`, its template branches and its `when` arms | ~1 hour | Vestigial once (2) lands; removing it prevents Option B being re-attempted later |
| 4 | RTopic bridge in `AppNotificationWebSocketHandler` | ~20 lines | After (2), so the published type is settled |

Steps 1–3 are one coherent change and should be one branch. Step 4 is independent.

## 7. What this analysis does not settle

- **Whether the socket's JSON shape should change.** Option A can preserve it exactly. Changing it
  is a frontend-coupled decision with no technical forcing function — `socket.service.ts` treats
  every message as "something changed" and refetches, so it reads almost none of the payload.
- **Whether `PredictionRunning` should reach the inbox.** It currently does not
  (`writesToInbox = false` territory — job progress is not history), and consolidation does not
  change that, but it makes the choice explicit per event rather than implicit in which API a
  producer happened to call.
- **Per-user delivery.** Still unbuilt, still wanted for the farmer portal. The session registry
  carries the user id, so after (2) it is one predicate — but it needs a producer that wants it.
