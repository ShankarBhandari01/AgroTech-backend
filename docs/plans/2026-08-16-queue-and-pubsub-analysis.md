# Queues, topics and deferred work — what exists, what is missing, what to build

**Date:** 2026-08-16
**Branch inspected:** `feat/realtime-cross-instance-fanout` (the `RTopic` bridge in
`AppNotificationWebSocketHandler` is present in the working tree and covered by an untracked test,
`app/src/test/kotlin/com/farmerxential/agri/notifications/RealtimeCrossInstanceTest.kt`)
**Data:** live `agrotech` database, read-only SELECTs, run 2026-08-16.

**Headline:** do not build a universal queue abstraction. The three async mechanisms differ in
their *durability contract*, which is the only thing an abstraction over them could hide, and
hiding it is what would break. There are four concrete, small, unrelated things worth doing, and
one of them — reconciling stuck ML predictions — is a bug that is visible in production data right
now: **5 of 66 prediction rows are terminally stuck, one of them for 22 days**.

---

## 1. Inventory

Every asynchronous / deferred mechanism found. "Survives restart" means: work already accepted is
still completed after the JVM is replaced (which every deploy does — one container, `restart:
always`, `docker-compose.prod.yml:79-101`).

| # | Mechanism | Kind | Where | Durability | On failure | Survives restart |
|---|---|---|---|---|---|---|
| 1 | ML prediction queue | Redis blocking queue (`RBlockingQueue`, JSON codec) | `platform/.../infra/queue/RedissonMlTaskQueue.kt:21-33`; port `MlTaskQueue.kt:9-13`; producer `PredictionTaskProducer.kt:16-20`; consumer loop `PredictionQueueConsumer.kt:62-81` | Redis RDB snapshot only (§Constraints) | Exception inside `processJob` → `PredictionFailedEvent` (`PredictionQueueConsumer.kt:120-130`), row marked failed. Death *between* `poll` and completion → job gone, no record | **No.** Destructive pop, no ack, no processing list. Queued-but-unpopped jobs survive only to the last RDB snapshot |
| 2 | Notification outbox | Postgres table + claim/retry/backoff | table `notification_outbox`; `NotificationOutboxService.kt:46-84`; SQL `NotificationOutboxR2dbcRepository.kt` (`claim`:65, `markRetry`:88, `reclaimStuck`:124) | Full — same Postgres, same transaction as the row it is about | 5 attempts, backoff 30s/1m/2m/4m/8m (`NotificationOutboxService.kt:74,100-101`); `PermanentDeliveryException` → immediate `FAILED`; unknown → retry | **Yes.** Rows stuck in `SENDING` >2min are returned to `PENDING` (`NotificationOutboxSweeper.kt:41`, `reclaimStuck`) |
| 3 | Outbox sweeper | `@Scheduled` poller (15s) | `NotificationOutboxSweeper.kt:33-56` | n/a (reads #2) | Whole sweep wrapped in `runCatching` → logged (`:54`) | Yes — restarts and resumes from the table |
| 4 | In-app inbox write | Postgres rows, one INSERT per recipient | `NotificationInboxWriterAdapter.kt:24-48`; SQL `NotificationR2dbcRepository.kt:20-34` (`ON CONFLICT (user_id, dedupe_key) DO NOTHING`) | Rows are durable; **the write attempt is not** | `runCatching` in `NotificationDispatcher.kt:149-151` swallows and logs. No retry, ever | Written rows: yes. A failed write: **no**, it is lost silently |
| 5 | Realtime cross-instance bridge | Redis pub/sub (`RTopic`) | `AppNotificationWebSocketHandler.kt:64-66` (topic), `:82-89` (publish), `:96-101` (subscribe), `:104-107` (unsubscribe) | **None** by design | Publish failure → falls back to local-only delivery (`:84-88`) | No, and correctly so |
| 6 | Per-session WebSocket sink | In-JVM `Sinks.many().unicast()` | `AppNotificationWebSocketHandler.kt:56,205`; emit `:128-134` | None | `FAIL_OVERFLOW`/`FAIL_NON_SERIALIZED` logged as a warning and the message dropped (`:132-134`) | No |
| 7 | Domain events | Spring `ApplicationEventPublisher`, in-process | published `PredictionQueueConsumer.kt:86,93,107,122`; consumed `DomainEventListener.kt:58,79,105,131,165` | None | Listener exception is a log line | No |
| 8 | Cache-aside | Redis `RMapCache` via Redisson reactive | `ReactiveRedisCache.kt:39-56`; TTLs `core/config/CacheProperties.kt:14-25`; tenant scoping `core/cache/TenantScopedCache.kt` | None needed | Read or write failure logged, falls through to loader (`:48,54`) | No (and irrelevant) |
| 9 | Device sessions / refresh tokens | Redis buckets + set, TTL'd | `DeviceSessionServiceImpl.kt:90-97,185-201` | Redis primary, **best-effort** Postgres mirror `user_sessions` (`:102-117`, 101 rows today) | Postgres mirror write is try/catch-and-log | Partially — Redis survives its own restart to the last RDB snapshot |
| 10 | Presence | Redis set per user, 90s TTL, re-applied by WS heartbeat | `DeviceSessionServiceImpl.kt:344-359,370`; heartbeat `AppNotificationWebSocketHandler.kt:194-201,242` | None needed — it is a liveness signal | Key ages out; user reads as offline | No, correctly |
| 11 | Live worker positions | Redis GEO set + hash, TTL'd | `FieldTrackingServiceImpl.kt:126-138,147+` | None — durable copy is `worker_locations` | Falls back to "no live positions" | No, correctly |
| 12 | API rate limiting | Redisson reactive `RRateLimiter` | `RateLimitingWebFilter.kt:80-93` | None needed | An exception propagates as a 500 (no `runCatching` here) | No, correctly |
| 13 | Sentinel tile rate limiting | In-memory token bucket, **per instance** | `SentinelTileRateLimiter.kt:21-35`, caveat stated at `:10-11` | None | Allows | No |
| 14 | Tile render dedupe | In-JVM `ConcurrentHashMap<String, Deferred>` | `SentinelTileServiceImpl.kt:51-52,76` | None | Re-renders | No |
| 15–20 | Scheduled jobs | `@Scheduled` | see table below | — | — | — |

### The `@Scheduled` set (all on one shared thread — see §1a)

| Job | Cadence | Body style | Failure handling |
|---|---|---|---|
| `NotificationOutboxSweeper.sweep` | 15s fixedDelay (`:33`) | `runBlocking` | `runCatching`+log (`:54`) |
| `NotificationOutboxSweeper.purge` | `0 30 3 * * *` (`:64`) | `runBlocking` | `runCatching`+log |
| `NotificationRetentionJob.purge` | `0 45 3 * * *` (`:27`) | `runBlocking` | `runCatching`+log |
| `FieldRetentionJob.closeAbandonedShifts` | `0 5 * * * *` (`:37`) | `runBlocking` | `runCatching`+log |
| `FieldRetentionJob.run` | `0 30 3 * * *` (`:51`) | `runBlocking` | `runCatching`+log |
| `MediaCleanupJob.sweepStaging` | 1h fixedRate (`:29`) | `CoroutineScope(IO).launch` — returns immediately | try/catch inside the coroutine |
| `MlHealthMonitorCronService.checkMlHealth` | 5m fixedRate (`:20`) | `CoroutineScope(IO).launch` | try/catch, logs only |
| `BatchInferenceCronService.runBatchInference` | 6h fixedRate (`:21`) | `CoroutineScope(IO).launch` | try/catch, logs only |

### 1a. The one finding in this section that is not a queue problem at all

There is **no `spring.task.scheduling.pool.size` anywhere** (`grep` over
`app/src/main/resources/application*.yml` returns nothing) and **no `TaskScheduler` /
`SchedulingConfigurer` bean anywhere** in the repo. Spring Boot's default scheduler pool size is 1.
So all eight jobs above share a single thread, and the five that use `runBlocking` hold it for the
whole run.

Two consequences, both observable from the constants above:

- `FieldRetentionJob.run` and `NotificationOutboxSweeper.purge` are on the **identical cron**
  `0 30 3 * * *`. They serialise. While `dropExpiredPartitions` runs its `DROP TABLE` loop
  (`FieldRetentionJob.kt:106-109`), the 15-second outbox sweep does not run at all.
- `MediaCleanupJob` and the two ML crons `launch` and return, so they do *not* block the thread —
  but they also have no overlap protection and no back-pressure, and `@Scheduled` gives them none
  once they detach.

Setting `spring.task.scheduling.pool.size: 4` is a one-line change and removes the whole class.

### 1b. `BatchInferenceCronService` does nothing

`BatchInferenceCronService.kt:26-28` calls the ML service every 6 hours with **hardcoded
coordinates** `9.3265, 12.3984`, logs the status, and discards the result. It is not a batch, it
does not iterate anything, and nothing consumes its output. It is a health check that duplicates
`MlHealthMonitorCronService`. Deleting it is a net negative diff. Flagged, not fixed.

---

## 2. Where bulk fan-out happens today, and what it costs

### 2a. `NotificationDispatcher.writeInbox` — one query in, N round trips out

`NotificationDispatcher.kt:120-152`:

1. Audience resolved in **one** SQL statement — `users.findByRolesInTenant`
   (`UserDirectoryService.kt:28-29` → `UserR2dbcRepository.findAllByTenantAndRoles`:160). Good.
2. Entries built in memory (`:134-145`).
3. `inbox.write(entries)` → **`NotificationInboxWriterAdapter.kt:27-42` is a `for` loop issuing one
   `insertIfAbsent` per recipient.** N recipients = N sequential R2DBC round trips on one
   connection, inside the caller's request path (`UsersServiceImpl.kt:299`,
   `DomainEventListener.kt:149,185,291`).

**What N actually is today.** Every event that writes to the inbox targets admins only:

| Event | `audienceRoles` | Source |
|---|---|---|
| `HighRiskFarmerDetected` | `ADMIN, SUPER_ADMIN, OWNER` | `HighRiskFarmerDetected.kt:51` |
| `FarmerPendingReview` | `ADMIN, SUPER_ADMIN, OWNER` | `FarmerPendingReview.kt:24` |
| `PredictionRunning` / `Completed` / `Failed` | `ADMIN_AUDIENCE` | `PredictionRunning.kt:20`, `PredictionCompleted.kt:25`, `PredictionFailed.kt:20` |

Live data:

```
tenants:  8
users per tenant:  32, 2, 1, 0, 0, 0, 0, 0
role holders in the whole deployment:
  FARMER 22, OFFICE_USER 4, EXTENSION_WORKER 4, OWNER 3, ADMIN 2, SUPER_ADMIN 1
admins per tenant:  3, 2, 1
notifications rows: 0     notification_outbox rows: 2 (both SENT)
```

**The largest inbox fan-out that can happen today is N = 3.** Three round trips, roughly 3 ms
against loopback Postgres. There is no fan-out problem. There is a fan-out *shape* problem waiting
for the first event that targets `FARMER` — at which point N jumps to the tenant's whole farmer
roster in one synchronous loop.

**Where it stops being adequate.** The loop costs ~1 ms per row (local Postgres round trip). It
becomes user-visible latency at N ≈ 200 (200 ms added to an HTTP response) and becomes a
connection-pool problem — 50 max, `application.yml:44-46` — at any N where several such dispatches
overlap. Concretely: **N ≈ 200 is the number.**

**The fix is not a queue, it is a multi-row INSERT, and the pattern already exists in this repo.**
`WorkerLocationQueryRepositoryImpl.insertBatch:25-53` builds a `VALUES (…), (…), …` list with
indexed bind parameters and one `ON CONFLICT DO NOTHING`, for up to 500 rows
(`LocationBatchRequest.kt:14`). Copying that shape into the inbox writer is ~20 lines and turns N
round trips into 1. Postgres's 65535 bind-parameter ceiling with 11 inbox columns caps a single
statement at ~5900 rows, so chunking at 1000 covers any tenant this product will have. **That
change alone raises the ceiling from N ≈ 200 to N ≈ 100,000 and needs no queue, no new
infrastructure and no new failure mode.**

### 2b. `NotificationOutboxSweeper` — sequential on purpose, and the comment is right

`NotificationOutboxSweeper.kt:44-52`: `findDue(BATCH_SIZE=50)`, then `for (row in due)
outboxService.attempt(row)`. The comment at `:48-50` justifies sequential execution by the shared
50-connection R2DBC pool. That reasoning holds.

Arithmetic on the constants:

- 50 rows per sweep, `fixedDelay` 15s measured from **completion**, so sweeps never overlap.
- `SmtpEmailChannel.send` is blocking JavaMail on `Dispatchers.IO` (`SmtpEmailChannel.kt:51-61`).
  At a realistic 0.5–2 s per SMTP handshake+send, a full batch of 50 takes 25–100 s.
- Effective sustained throughput: **50 messages per (15 s + 50 × send latency)** ≈ **0.5–1.2
  messages/second.**

That is exactly the "roughly 1 message/second sustained" ceiling written down in
`docs/plans/NOTIFICATIONS_PLAN.md:457-458` and the sweeper's own kdoc (`:30-32`). The arithmetic confirms
the estimate rather than contradicting it. **1 msg/s sustained is the number.**

Current load: 2 outbox rows have ever existed, both `SENT`. `notifications.enabled` defaults to
`false` and `notifications.email.provider` defaults to `log` (`application.yml:121-128`), so the
outbox is not yet carrying production mail at all. Measuring the insert rate after the feature is
switched on is the evidence that settles this, as the plan says.

### 2c. The ML queue — throughput is fine, *reliability is not*, and the data proves it

`PredictionQueueConsumer.kt:65-79` is strictly serial: poll, await the whole FastAPI call, poll
again. One job in flight per instance. Throughput ceiling = 1 / (ML latency). At 2 s per inference
that is 0.5 jobs/s ≈ 43,000/day.

Observed load: **66 `farmer_predictions` rows between 2026-07-25 and 2026-08-16 — about 3 per
day.** Throughput is four orders of magnitude from the ceiling. It will not be the problem.

The reliability gap is already the problem:

```
select status, count(*), min(created_at) from farmer_predictions
 where status in ('queued','running','pending') group by 1;

 pending | 1 | 2026-07-26 00:00:00
 queued  | 3 | 2026-07-25 18:56:02
 running | 2 | 2026-08-10 03:37:11
```

Five of 66 rows (7.6%) are in a non-terminal state, the oldest **22 days** old. `grep -rn QUEUED`
across `app/src/main` and `platform/src/main` finds only writers (`PredictionServiceImpl.kt:174`,
entity/DTO defaults) — **nothing ever reads a `queued` row back.** There is no reconciler, no
timeout, no dead-letter. A job popped off Redis and lost to a deploy leaves its Postgres row in
`queued` forever, and the UI shows a spinner that never resolves.

This is the exact failure `docs/plans/NOTIFICATIONS_PLAN.md:420-431` describes ("destructive read with no
acknowledgement… the job vanishes with no record it existed") and accepts as tolerable for
predictions because they are re-triggerable. That acceptance is defensible — **but re-triggering
requires something to notice, and nothing does.**

### 2d. Per-item loops that are not queues but behave like N+1

- `DeviceSessionServiceImpl.getAllActiveSessions:236-246` does a Redis `SCAN user_session:*` across
  **the whole deployment** and then one `GET` per key, then filters by tenant in application code
  (`:249`). Cost is O(total live sessions), paid by every admin who opens the sessions screen, and
  it is called again inside `getOnlineUsers:296`. 101 rows in the Postgres mirror today; the
  problem starts at a few thousand concurrent sessions. Fix is a key namespace change
  (`user_session:{tenantId}:{id}`), not a queue.
- `FieldRetentionJob.dropExpiredPartitions:106-109` loops `DROP TABLE` — bounded by months, fine.
- `MediaCleanupJob.sweepStaging:38-42` deletes bytes then row per record, sequentially, on
  `Dispatchers.IO`. Bounded by the staging TTL; fine at current volume.

---

## 3. Is a universal queue interface the right answer? No.

The three mechanisms are not three implementations of one idea. They are three different answers to
three different questions, and the difference is precisely the durability contract:

| | ML queue | Notification outbox | Realtime topic |
|---|---|---|---|
| Consumer | a *different process* (FastAPI container) reached over HTTP by a JVM worker loop | the same process, same database | every *peer JVM instance* |
| Delivery guarantee wanted | at-least-once, eventually | exactly-once-ish with visible retry state and an audit trail | at-most-once, right now or never |
| Atomicity with a DB row | none — the row is written first, separately (`PredictionServiceImpl.kt:172-186`) | **required** — the outbox row and the `users` row commit together, `NOTIFICATIONS_PLAN.md:449-451` | meaningless |
| Retry state lives | nowhere | in columns: `attempts`, `next_attempt_at`, `last_error` | nowhere |
| Acceptable to lose | yes (re-triggerable) | **no** (it is somebody's activation link) | yes (the inbox row is the recoverable copy, `NotificationDispatcher.kt:110-112`) |
| Ordering | FIFO, incidental | irrelevant | irrelevant |

A single `Queue<T>` interface over these can only expose the intersection: `enqueue` / `consume`.
Everything a caller actually needs to know — *will this survive a deploy? can I ask what happened
to it? does it commit with my transaction?* — is exactly what the intersection drops. A developer
holding that interface cannot tell whether they are using the store that keeps `attempts` and
`last_error` for the admin screen, or the one that loses in-flight work to a `docker compose up -d`.
That is not a leaky abstraction, it is an actively misleading one: the abstraction's whole purpose
would be to make two things look alike that must be chosen between on the grounds it hides.

There is also a scale argument, which is the weaker of the two but worth stating: the interface
would have **two** implementations, one of which has a single call site
(`PredictionServiceImpl.kt:181`) and the other of which has one consumer that *is* its own sweeper.
`MlTaskQueue` (`MlTaskQueue.kt:9-13`) is already an interface with exactly one implementation,
justified in its own kdoc by broker-swappability. That is the right amount of abstraction and it is
already there.

**The honest boundaries, stated as a rule someone can apply:**

> **Does the work need to survive a deploy?**
> **Yes** → Postgres. A table with a status column and a `@Scheduled` claimer. The outbox is the
> template; `reclaimStuck` (`NotificationOutboxR2dbcRepository.kt:124`) is the part people forget.
> **No, but it must reach a different process** → the Redis queue. Accept the loss window, and
> **write down in Postgres that the job exists** so something can notice it never finished.
> **No, and it is only interesting to whoever is connected right now** → the Redis topic.

That rule is three sentences in `docs/ARCHITECTURE.md`. It costs nothing to maintain and it
conveys more than an interface would.

---

## 4. Redis pub/sub — what belongs on it and what does not

`RTopic` is fire-and-forget: no persistence, no acknowledgement, no delivery guarantee, and a
subscriber that is disconnected for 200 ms simply misses those messages. Redis does not buffer for
absent subscribers.

**Legitimate, and correctly done.** `AppNotificationWebSocketHandler.kt:82-89` — cross-instance
WebSocket fan-out. Three properties make this the right fit, and each is already handled in the
code:

- The message is only interesting to a socket that is open *now*. A subscriber that missed it had
  nobody to deliver it to.
- The durable copy exists elsewhere: `writeInbox` runs first, `NotificationDispatcher.kt:65` before
  `:66`, and the kdoc at `:110-112` says so explicitly.
- The publishing instance deliberately does **not** also deliver locally (`:73-77`), so there is
  one delivery path rather than a local/remote asymmetry.

One nit on the current implementation: the Redis-outage fallback at `:84-88` catches a publish
*exception*. Redis `PUBLISH` returning `0` (no subscribers — e.g. this instance's own listener died
and `subscribe()` is not re-established) is not an exception, so a silently-unsubscribed instance
delivers nothing and logs nothing. Redisson auto-resubscribes on reconnect, so this is a narrow
window; noting it rather than proposing code.

**Things that would be tempted onto the topic and must not go there:**

| Candidate | Why it is tempting | Why not |
|---|---|---|
| Notification delivery ("just publish, let a subscriber send the email") | removes the 15 s sweep latency | No persistence, no `attempts`/`last_error`, and it cannot join the `users` INSERT transaction. This is exactly what `NOTIFICATIONS_PLAN.md:420-455` argues against, and RDB-only Redis makes it worse than the argument assumes |
| Cross-instance **cache invalidation** | the obvious use of a topic, and multi-instance is imminent | A missed invalidation message means an instance serves stale data with no way to detect it. TTLs here are already short (dashboard 1 min, `CacheProperties.kt:21`); let them expire. If invalidation is genuinely needed later, the correct primitive is a Redis key with a version counter that readers check, not a message they might miss |
| Presence changes | "user went online" feels like an event | Presence is already correct as *state* with a TTL (`DeviceSessionServiceImpl.kt:344-359`). State is self-healing; a missed event is not. Do not convert it |
| Waking the outbox sweeper on insert | removes up to 15 s of latency | A missed wake-up means a message sits until the next poll — which is fine — but people then shorten or remove the poll, and the miss becomes permanent. If sweep latency matters, use Postgres `LISTEN/NOTIFY`, which is what the plan already names (`NOTIFICATIONS_PLAN.md:458`) and which is in the same transaction as the insert |
| Distributed lock so only one instance runs `@Scheduled` jobs | real problem once there are 2 instances (§1a) | A topic is not a lock. Redisson `RLock` on RDB-only Redis is also the wrong tool for a job that does `DROP TABLE`. Use a Postgres advisory lock — `pg_try_advisory_lock` — same transaction, same durability as the work itself |

---

## 5. What to build, ranked, with triggers

> **Status, 2026-08-16 — every item below has been addressed one way or the other.**
>
> | # | Item | Outcome |
> |---|---|---|
> | 1 | Reconcile stuck ML predictions | **Built** — `StrandedPredictionReaper`, plus V40 which the sweep could not work without |
> | 2 | `spring.task.scheduling.pool.size` | **Built** — set to 4, with the reasoning in `application.yml` |
> | 3 | Batch the inbox insert | **Not built.** Trigger recorded on `ADMIN_AUDIENCE`, which is where an audience gets widened |
> | 4 | Tenant-scope the session keys | **Not built.** Trigger recorded on `getAllActiveSessions` itself |
> | 5 | Advisory lock on destructive jobs | **Not built.** Trigger recorded in `docker-compose.prod.yml`, beside the replica decision |
> | 6 | Delete `BatchInferenceCronService` | **Done** — and it carried `@EnableScheduling`, so scheduling moved to `AgriApplication` first. Deleting it blind would have stopped every scheduled job with no compile error |
> | 7 | Universal queue abstraction | **Not built, and not planned.** See below |
> | 8 | `LISTEN/NOTIFY` for the outbox | **Not built.** See below |
>
> Items 3, 4 and 5 are deliberately recorded in code rather than only here: a trigger in a document
> is one nobody reads at the moment it fires. Items 7 and 8 have no such home — they are decisions
> not to build something, and the trigger is a measurement rather than an edit — so they live here.


### 1. Reconcile stuck ML predictions — **do this**

**Problem.** 5 of 66 prediction rows are terminally non-terminal, the oldest 22 days
(query in §2c). Nothing reads a `queued` row back. The user sees a permanent spinner.
**Size.** ~25 lines. One repository query (`status IN ('queued','running','pending') AND created_at
< now() - interval '15 minutes'`) plus a `@Scheduled` that marks them `failed` with a reason — or
re-enqueues them, which is safe because the ML call is idempotent. `NotificationOutboxSweeper` and
`FieldRetentionJob` are both working templates.
**Trigger.** Already met. This is a live data-quality bug, not a scaling concern.

### 2. `spring.task.scheduling.pool.size: 4` — **do this**

**Problem.** Eight `@Scheduled` jobs on one thread; five block it with `runBlocking`; two share the
identical `0 30 3 * * *` cron. A slow partition drop stalls the outbox sweep (§1a).
**Size.** One line in `application.yml`.
**Trigger.** Already met. Cost of not doing it is silent latency; cost of doing it is one line.

### 3. Batch the inbox insert — **do this when the first non-admin audience appears**

**Problem.** `NotificationInboxWriterAdapter.kt:27-42` is N sequential INSERTs in a request path.
**Size.** ~20 lines, copying `WorkerLocationQueryRepositoryImpl.insertBatch:25-53` verbatim in
shape. Chunk at 1000 (bind-parameter ceiling ~5900 for 11 columns).
**Trigger.** The first `NotificationEvent` whose `audienceRoles` is not the admin trio — i.e. any
event targeting `FARMER` or `EXTENSION_WORKER`. Until then N ≤ 3 and this is 20 lines of unpaid
work. **Secondary trigger:** any tenant exceeding ~200 users in an audience role.

### 4. Tenant-scope the session key namespace — **do this when sessions grow**

**Problem.** `getAllActiveSessions:236-246` SCANs every session key in the deployment and issues
one GET each, per admin page load (§2d).
**Size.** Change `sessionKey` to include the tenant, plus a migration window where both patterns are
read. ~30 lines.
**Trigger.** >2000 concurrent sessions, or the admin sessions endpoint appearing in slow-request
logs. Today: 101 rows.

### 5. Postgres advisory lock around the destructive `@Scheduled` jobs — **when a second instance exists**

**Problem.** Every `@Scheduled` job runs on every instance. `FieldRetentionJob.run` executes `DROP
TABLE`; `MediaCleanupJob` deletes bytes. The outbox is already safe (its `claim` at
`NotificationOutboxR2dbcRepository.kt:57-65` is the lock), and `FieldRetentionJob` is written
idempotently (`CREATE TABLE IF NOT EXISTS`, `DROP TABLE IF EXISTS`), so the real exposure is
duplicated work rather than corruption.
**Size.** ~15 lines: `SELECT pg_try_advisory_lock(<job hash>)` guard.
**Trigger.** The moment `docker-compose.prod.yml` gains a second app replica. The `RTopic` work on
this branch is the signal that this is being planned — do not merge a second instance without this.

### 6. Delete `BatchInferenceCronService` — **optional, negative diff**

Hardcoded coordinates, discarded result, duplicates `MlHealthMonitorCronService` (§1b).
**Trigger.** Next time anyone touches that package.

### 7. A universal queue abstraction — **do not build. Ever, on current evidence.**

**Trigger that would change this:** three or more *durably-required* asynchronous workloads with
the *same* contract — same durability requirement, same retry semantics, same relationship to the
enclosing transaction. Today there is exactly one (the outbox). Two workloads with different
contracts is the case where two honest concrete implementations beat one dishonest interface.

### 8. `LISTEN/NOTIFY` to wake the outbox sweeper — **do not build, and not "yet"**

> **Correction, 2026-08-16.** This item was framed as deferred pending a rate trigger. That
> understates it: there is no case where a wake signal helps. `NotificationDispatcher` attempts
> delivery INLINE at the moment it writes the row, so a successful send never waits for the sweep.
> What reaches the sweeper is only what did not resolve inline — a provider that was down, a process
> that died, or a pending backoff — and waking early on a backoff defeats the spacing that exists to
> stop hammering a provider that just failed. The original text follows for the throughput argument,
> which still stands on its own.

**Trigger.** Sustained outbox insert rate above **1 row/second** measured over a week, or a p95
notification latency complaint. Today: 2 rows total, ever, and the feature ships disabled
(`application.yml:122`). The plan already named this upgrade path
(`NOTIFICATIONS_PLAN.md:457-458`) and it remains additive — nothing needs to be designed for it now.

---

## Constraints checked against every recommendation

- **One VM, no new broker, no second datastore.** Nothing above adds a dependency. Items 1, 2, 3, 5
  are Postgres or config. Item 4 is a Redis key rename.
- **Redis is RDB-only** — verified: `docker-compose.prod.yml:35-44` runs stock `redis:7-alpine`
  with no `command:` override and no mounted `redis.conf`, so `appendonly` is `no`. Nothing above
  puts new durability requirements on Redis.
- **Postgres is already in every transaction.** Items 1, 2, 3 and 5 all land there, which is where
  the outbox already deliberately put the durability story.

## Where this document is inferring rather than observing

- SMTP send latency (0.5–2 s) is an assumption, not a measurement — the outbox has never sent real
  mail in this deployment. The 1 msg/s sweeper ceiling follows from it and from the observed
  constants `BATCH_SIZE = 50` and `sweep-interval-ms = 15000`.
- ~1 ms per R2DBC round trip for the inbox loop is a loopback-Postgres estimate, not a benchmark.
  The N ≈ 200 threshold moves with it.
- Spring Boot's default scheduler pool size of 1 is inferred from framework defaults plus the
  verified *absence* of any override in this repo, not from a running-process thread dump.
- Whether Spring's suspend `@EventListener` handlers (`DomainEventListener.kt:58,79,…`) run detached
  is taken from the analysis already written into `NotificationDispatcher.kt:24-31`, which describes
  that behaviour from a verified incident. It was not re-verified here.
- The one `running` prediction from 2026-08-16 13:34 may be genuinely in flight rather than stuck;
  the count of *definitely* stuck rows is therefore 4, not 5.
