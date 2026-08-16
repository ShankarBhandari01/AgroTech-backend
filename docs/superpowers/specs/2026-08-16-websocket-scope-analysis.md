# Realtime delivery: fan-out scope and the single-instance problem

**Date:** 2026-08-16
**Status:** Analysis. No code changed.
**Builds on and partly contradicts:** `.superpowers/sdd/2026-08-16-notification-inbox-phase-1/progress.md`
lines 130–136 ("Analysis (user-requested): the single-instance Sinks fan-out") and
`docs/superpowers/specs/2026-08-16-notification-inbox-design.md` §5.

---

## Executive summary

The scoping question turns out to be the least interesting thing about this code.

The fan-out cost is negligible and provably so: `PredictionQueueConsumer` is a single serial
coroutine that blocks on an HTTP call per job, and the largest tenant in `agrotech` has 32 users.
The absolute peak is on the order of 100 predicate evaluations per second. Nobody should spend an
afternoon on that.

But while measuring it I found two defects in the shared sink, both reproduced against the exact
`reactor-core-3.6.8.jar` this project resolves:

1. **The sink dies permanently the first time every client disconnects.** `Sinks.many().multicast()
   .onBackpressureBuffer()` is constructed with `autoCancel = true`. When the subscriber count
   drops to zero, the sink is terminated for the life of the JVM. Every later `tryEmitNext` returns
   `OK` and is discarded; every later session subscribes to an already-completed flux and receives
   nothing, forever. This is single-instance, live today, and completely silent.
2. **One stalled browser tab stops delivery for everyone, in every tenant.** The 256-element buffer
   is shared across all subscribers, not per-subscriber, and the drain loop is gated on the
   *minimum* outstanding request across subscribers. In the reproduction, one subscriber that
   stopped requesting reduced a healthy peer from 500 messages to 1, after which emissions failed
   with `FAIL_OVERFLOW` — a return value line 39 discards.

Both are cured by the same small change: **one sink per session, held in a `ConcurrentHashMap`.**
That is the recommendation. It is smaller than any of the tenant/user keying schemes, and it makes
the O(S) filter fan-out an explicit loop you can read instead of a Reactor operator whose failure
modes you have to decompile to understand.

The single-instance/multi-replica argument in the ledger is **correct in its conclusion and wrong in
one of its supports** — the 60-second poll does not do what the ledger says it does. Details in §3.

---

## 1. The fan-out shape

### 1.1 What exists

`AppNotificationWebSocketHandler.kt:35` holds one process-wide sink:

```kotlin
private val sink = Sinks.many().multicast().onBackpressureBuffer<NotificationPayload>()
```

`broadcastStatus` (`:37–40`) emits into it and discards the `EmitResult`. Each session subscribes
its own view at `:103–107`:

```kotlin
val output = sink.asFlux()
    .filter { it.tenantId == ctx.tenantId && (it.audienceRoles.isNullOrEmpty() || ...) }
    .doOnNext { logger.info("[WS] session=${session.id} -> ...") }
    .map { payload -> session.textMessage(objectMapper.writeValueAsString(payload)) }
```

### 1.2 Actual cost with S sessions and M messages/second

**Bounding M first, because it collapses the question.** Producers are the five
`broadcastStatus` call sites in `PredictionEventListener` (`:61, :118, :148, :163, :212`). Four of
the five are driven by `PredictionQueueConsumer.startQueueListener` (`PredictionQueueConsumer.kt:65–81`),
which is *one* coroutine running `while (true) { poll(5s); processJob(job) }` with no concurrency,
and `processJob` suspends on a FastAPI round-trip at `:90`. One job yields at most three payloads
(`STARTED` `:86`, `COMPLETED` `:93`, and conditionally `HIGH_RISK_FARMER_DETECTED` `:107`). So

```
M ≤ 3 / (ML round-trip latency)
```

structurally — not by policy, by the shape of the loop. The fifth producer, `FARMER_PENDING_REVIEW`,
is driven by human registrations (`RegisterUserUseCase.kt:221`).

Observed volume in `agrotech`: 66 rows in `farmer_predictions` between 2026-07-25 and 2026-08-16;
busiest single day 29. That is ~3 messages per *day* on average.

**Bounding S.** `users` holds 35 rows across 8 tenants; the largest tenant has 32. One socket per
browser tab (`socket.service.ts` exports a module singleton `socketService`), so S has a hard
ceiling around 35–70 and a realistic value in the single digits.

**Predicate evaluations:** exactly S per emitted message, so `O(S·M)`. At an unreachable peak
(35 sessions, 3 msg/s) that is ~105 evaluations/second, each a `String ==` plus a set-membership
test over at most 7 role names (`roles` table: 7 distinct names). This is not a cost. It is noise.

**Object retention:** `NotificationPayload` is **not** copied per subscriber. `SinkManyEmitterProcessor`
holds a single shared `Queue` and hands the same reference to every `EmitterInner`. Retention is
therefore `O(min(queue depth, 256))` references, **not** `O(S)` payloads. The genuinely per-session
work is downstream of the filter: `objectMapper.writeValueAsString(payload)` at `:107` runs once
per *surviving* session, so a `PredictionCompleted` payload carrying a full nested `PythonMlResponse`
is serialised S times. Also S `INFO` log lines per message at `:106`. Both are real but, at these
volumes, still nothing.

**Conclusion on cost: there is no performance case for narrowing the fan-out.** Anyone who proposes
sharding this sink for throughput reasons is optimising a system that emits three messages a day.

### 1.3 What `onBackpressureBuffer` actually does — the part that matters

I decompiled the resolved artifact rather than trusting the javadoc.
`SinksSpecs$UnsafeSpecImpl.onBackpressureBuffer()` compiles to:

```
new SinkManyEmitterProcessor(true /* autoCancel */, Queues.SMALL_BUFFER_SIZE /* 256 */)
```

Two consequences, both verified by running a standalone reproduction against
`~/.gradle/caches/.../reactor-core-3.6.8.jar` (Java 22, no Spring):

#### Finding A — the buffer is shared, and one stalled subscriber stalls all of them

`SinkManyEmitterProcessor` has a single `volatile Queue<T> queue` field. Its drain loop emits only
the *minimum* outstanding request across all `EmitterInner`s. A subscriber that stops requesting
therefore pins the drain at zero, the shared queue fills to 256, and further `tryEmitNext` calls
return `FAIL_OVERFLOW`.

Reproduction output (one healthy subscriber, one that requests 1 and never again, 500 emits):

```
=== slow/stalled subscriber vs healthy subscriber ===
emits accepted before failure = 257, first failure = FAIL_OVERFLOW
healthy subscriber received = 1   >>> would be 500 if the stalled peer did not matter
```

So: **the buffer grows once, not per subscriber, and yes — one stalled browser tab can silence
every other connected user, including users in other tenants.** The overflow is invisible because
`broadcastStatus` (`:39`) ignores the return value.

*Inference, flagged as such:* the step I did not execute is whether a real WebFlux/Reactor-Netty
session actually stops requesting when a browser stops draining its TCP receive window.
`ReactorNettyWebSocketSession.send` ties demand to channel writability, so it should; I did not
stand up a stalled client to prove it. The Reactor half — that a non-requesting subscriber starves
its peers — is observed, not inferred.

#### Finding B — the sink is permanently dead after the first time everyone disconnects

`SinkManyEmitterProcessor.remove()` contains:

```
121: ifeq 184                      // CAS of the subscribers array succeeded
124: getfield autoCancel
131: if new array != EMPTY -> skip
139: Operators.terminate(S, this)  // s := CancelledSubscription
160: terminate()                   // subscribers := TERMINATED
165: queue.clear()
```

and `checkTerminated` (in the drain path) independently does `if (s == cancelledSubscription() &&
autoCancel) { terminate(); queue.clear(); return true; }`. `add()` returns `false` once
`subscribers == TERMINATED`, and `subscribe()` responds to that by calling `actual.onComplete()`.

Reproduction output, both orderings:

```
=== A: a broadcast happens BEFORE the first client connects ===
emit#0 (no subscriber yet) -> OK
  A got m0                              <- 256-element warm-up replay to the first subscriber
subscriberCount after A subscribes = 1
  A got m1
subscriberCount after A leaves = 0
emit#2 (nobody connected) -> OK
  B onComplete                          <- new session completes immediately
subscriberCount after B subscribes = 0
emit#3 (B is connected) -> OK           <- reports OK, delivers nothing
RESULT: A received 2, B received 0   >>> B SHOULD have received 1 (m3)

=== B: first client connects BEFORE any broadcast ===
  ... identical outcome: B received 0
```

Read that carefully. **`tryEmitNext` returns `OK`.** Checking the return value would not catch it.
The `[WS] broadcast ...` line at `:38` still prints on every emit. The only observable signature is
the *absence* of the `[WS] session=... -> jobId=` line at `:106` — i.e. a log grep for broadcasts
with no matching per-session line.

The trigger is not exotic. It is "every user closed the last browser tab once", which happens every
night. From that moment until the next deploy, realtime notifications are gone and the product
degrades silently to the 60-second poll.

A note on why the warm-up replay in scenario A is also undesirable on its own: the first client to
connect after a restart receives up to 256 buffered payloads emitted before it existed — stale
prediction statuses from earlier in the JVM's life, tenant-filtered but temporally wrong.

I have deliberately not fixed either of these. They are the strongest argument in this document and
they belong in a change with a test, not in an analysis.

### 1.4 The alternatives

| Option | Bookkeeping on connect / disconnect | Last subscriber leaves | Verdict |
|---|---|---|---|
| **Status quo** — one process sink | none | **sink dies permanently** (Finding B) | broken |
| **Sink per tenant** — `Map<tenantId, Sinks.Many>` | `computeIfAbsent` on connect; on disconnect you must decide whether to evict | Same `autoCancel` trap, now per tenant. Evicting on zero subscribers races a concurrent connect; not evicting leaks one sink per tenant (8 today, unbounded as tenants grow) | Cuts predicate count by tenant count. Buys nothing that matters; keeps both bugs; adds a race |
| **Sink per user** — `Map<userId, Sinks.Many>` | same, one entry per user (35 today) | same trap, finer grain; eviction race is now per user and hit far more often | Strictly worse bookkeeping than per-tenant for the same non-benefit |
| **Registry of per-session sinks** — `ConcurrentHashMap<String, Session>` keyed on `session.id` | `put` in the `flatMap` at `:78`, `remove` in the existing `doFinally` at `:114` — the hooks already exist and already do presence bookkeeping | Nothing to reason about. A sink with one owner dies with its owner; the map entry is removed on the same line that calls `markOffline` | **Recommended** |

The per-session registry wins on every axis that matters here:

- `autoCancel` becomes irrelevant: each sink has exactly one subscriber for its whole life, and the
  session and the sink are created and destroyed together.
- The 256-element buffer becomes genuinely per-client, which is what everyone already assumed it
  was. A stalled tab overflows only its own buffer.
- The filter stops being a Reactor predicate applied S times inside a drain loop and becomes an
  explicit loop over the map's values in `broadcastStatus` — the same S comparisons, but readable,
  and each session's own `tryEmitNext` result is individually inspectable.
- Disconnect bookkeeping is free because `doFinally` at `:114` is already doing exactly this shape
  of cleanup for presence.
- Zero change to the wire format. No coordinated frontend deploy.

Sketch (not to be applied from this document):

```kotlin
private data class Conn(val ctx: SessionCtx, val sink: Sinks.Many<NotificationPayload>)
private val conns = ConcurrentHashMap<String, Conn>()

override fun broadcastStatus(payload: NotificationPayload) {
    conns.values.forEach { c ->
        if (c.ctx.matches(payload)) c.sink.tryEmitNext(payload)   // unicast().onBackpressureBuffer()
    }
}
```

`Sinks.many().unicast().onBackpressureBuffer()` is the right constructor: exactly one subscriber, a
buffer that is genuinely this client's, and no `autoCancel` semantics to trip over.

---

## 2. Message-level scope

### 2.1 Is filtering *after* fan-out a confidentiality issue?

**No. It is not even wasted work worth naming.** The `filter` at `:105` sits *before* the `map` at
`:107`, so a session outside the audience never serialises the payload and never writes a byte. All
that is shared is a JVM object reference between two operators inside one process, which is not a
disclosure by any definition. The cost of a filtered-out session is one string comparison.

Moving the filter "before fan-out" (i.e. into `broadcastStatus`) is worth doing — but for the
reasons in §1.4, not for confidentiality. The recommendation and the confidentiality question are
independent.

### 2.2 Does a producer put data in `result` that a filtered-out recipient should not get?

The real issue is not *where* the filter runs. It is that **two of the three inbox-worthy producers
set no `audienceRoles` at all**, so "filtered out" never happens, and `result: Any?`
(`NotificationPayload.kt:8`) carries a lot.

**Named concretely — the producer and the field:**

> **`PredictionEventListener.onPredictionCompleted`, `PredictionEventListener.kt:118–126`, the
> `result = event.result` argument.**

`event.result` is the whole `PythonMlResponse`. Serialised to every socket in the tenant, that is
`risk_score_percent`, `probabilities`, `top_risk_factors`, `risk_assessment` (including
`expected_loss_usd`), `crop_health`, `microclimate_metrics`, `spatiotemporal_indices`, `field_id`,
`crop_type`, `phenology_stage`, `prediction_id`, `model_version`. It is a complete financial and
agronomic profile of one identified farm.

There is no `audienceRoles` on that payload. `SecurityConfig.kt:64` gates `/ws/notifications` with a
bare `.authenticated()` — no role requirement. And `agrotech` currently holds **20 active `FARMER`
accounts, all with a `password_hash`**, 32 of the 35 users sitting in a single tenant. So any
farmer who logs in receives every other farmer's full risk assessment in real time.

Second instance, same shape: **`handleHighRiskFarmerDetected`, `:163–174`** —
`result = mapOf("riskScore", "dominantHazard", "recommendedAction")` with `jobId = event.farmerId`,
again with no `audienceRoles`.

Two honest qualifications:

- The durable path makes the *same* choice deliberately. `HighRiskFarmerDetected.kt:32` sets
  `inboxAudienceRoles = emptyList()`, and its KDoc argues the case: *"an extension worker in the
  field is exactly who should hear this, not only the admins."* The socket and the inbox agree, so
  for `HIGH_RISK_FARMER_DETECTED` this is a **product decision that should be revisited now that
  "everyone in the tenant" demonstrably includes 20 farmer accounts** — not a bug in the transport.
  `PredictionCompleted` has no such deliberation behind it and no inbox counterpart to agree with.
- *Inference, flagged:* I did not verify that farmers actually log into `agri-ews` today. There is
  no `src/middleware.ts` and no route-level role gate, and `NotificationPopover` is mounted
  unconditionally in `Header.tsx:134` for every `/dashboard` route, so nothing *stops* them. Whether
  anyone has is an operational question I could not answer from the repo.

The third producer shows the fix is already available and costs one line:
**`handleFarmerPendingReview`, `:212–221`** sets `audienceRoles = listOf("ADMIN", "SUPER_ADMIN",
"OWNER")` and is correctly restricted. Nothing architectural is needed — the mechanism exists and
two call sites simply do not use it.

### 2.3 A smaller point about `result: Any?`

`result: Any?` means the wire shape is whatever Jackson makes of whatever the producer passed. The
frontend consumes it untyped (`socket.service.ts` dispatches `payload: any`), so nothing breaks, but
it also means no reviewer can tell from `NotificationPayload.kt` what goes over the wire. Given that
`NotificationPopover.tsx:66` only listens for two status strings and then just calls
`invalidateQueries` — deliberately, per its own comment: *"The socket says only 'something changed'"*
— **the frontend does not read `result` at all for either inbox event.** Dropping `result` from
those two payloads would be a pure subtraction with no coordinated deploy. Not urgent; noted because
it is the cheapest possible version of "narrow the message scope".

---

## 3. The single-instance problem — verifying the ledger

The ledger claim (progress.md:131–136), restated: not a live bug, because nginx has one upstream and
compose has one `app`; the inbox turns a missed push into a delay; the frontend's 60-second poll is
the load-bearing mitigation.

### 3.1 Topology — confirmed

- `nginx/default.conf.template:20–23`: `upstream app_upstream { server app:8080; keepalive 32; }`.
  One server line. No load balancing to do.
- `docker-compose.prod.yml:69–72`: one `app` service. No `deploy:`, no `replicas:`.
- Memory: `Dockerfile:53` sets `-XX:MaxRAMPercentage=75.0` with no container limit, on a 3.9 GB VM
  shared with Postgres, Redis and the FastAPI container. There is no room for a second JVM.

**Additional constraint the ledger missed:** `docker-compose.prod.yml:72` pins
`container_name: agri-app`, with a comment explaining that the deploy workflow's health check does
`docker exec agri-app`. **Compose refuses to scale a service that declares `container_name`.** So
"add a replica" is not a one-line change — it requires removing `container_name` *and* fixing the
deploy workflow's health check *and* adding a second nginx upstream line. That is a good thing: it
makes the trigger loud and impossible to reach by accident. It should be recorded as part of the
trigger definition.

### 3.2 The poll — the ledger is wrong here

The ledger says the badge "self-heals within 60s via `useUnreadCountQuery`'s `refetchInterval`". The
interval is real (`agri-ews/src/lib/queries/notifications/notifications.ts:35`, `refetchInterval:
60_000`, `staleTime: 30_000`) and `NotificationPopover.tsx:35` does call it unconditionally, with
the popover mounted globally in `Header.tsx:134`. So far so good.

But `agri-ews/src/app/providers.tsx:43–44` sets, globally:

```ts
refetchOnWindowFocus: false,
refetchOnReconnect: false,
```

and `useUnreadCountQuery` does not set `refetchIntervalInBackground`, which defaults to `false`.
TanStack Query only fires an interval tick when the window is focused unless
`refetchIntervalInBackground` is set. Therefore:

- **On a backgrounded tab the poll does not run, and there is no focus refetch to catch up.** The
  badge is stale for as long as the tab is unfocused, plus up to another 60 s after refocus.
- **After a network blip there is no reconnect refetch either.** The socket gives up after
  `MAX_RECONNECT_ATTEMPTS = 6` (`socket.service.ts:35`) and only resumes on an explicit
  `connect()`; with `refetchOnReconnect: false` the poll is the only remaining path, and it is
  focus-gated.

So the accurate statement is: **the badge self-heals within 60 seconds *of the tab being focused*,
not within 60 seconds of the event.** For the product this is fine — nobody is looking at a badge on
a tab they are not looking at — but the ledger's phrasing overstates the guarantee, and anyone
reasoning from it about SLAs would be misled. The ledger's *warning* stands and gets stronger:
deleting the interval as a "performance optimisation" would leave literally no non-socket path to a
fresh badge short of a remount.

### 3.3 Severity is higher than the ledger concluded — but not for the multi-replica reason

The ledger frames the missed push as a hypothetical that requires a second replica. **Finding B
(§1.3) shows the push is already lost on a single instance, permanently, after the first time every
tab closes.** So the poll is not a hedge against a topology we do not have — it is, quite possibly,
the *only* mechanism keeping the badge current in production right now.

That is a direct disagreement with the ledger's "the failure mode is unreachable in the current
topology". The multi-replica failure mode is unreachable. A different, worse one is not.

*How to check this against production without deploying anything:* grep the app logs for `[WS] broadcast`
(`:38`) and `[WS] session=... ->` (`:106`). Every broadcast that lands while a session is open must
be followed by at least one per-session line. A run of `[WS] broadcast` with no matching per-session
lines, while `[WS] session=... connected` lines are also present, is Finding B in the wild.

### 3.4 What changes with a second replica

`PredictionQueueConsumer` polls a Redisson `RBlockingQueue` (`RedissonMlTaskQueue.kt:26, :31`), so on
two replicas the job is consumed by exactly one of them — that part works correctly. The Spring
`ApplicationEvent` it publishes is in-process, so `PredictionEventListener` and therefore
`broadcastStatus` run only on the winning replica, and only that replica's connected sessions see the
push. Whether a given user gets a realtime notification becomes a coin flip on which replica nginx
happened to route their socket to. The inbox row is unaffected (written to Postgres), so the ledger's
"delay, not loss" holds.

### 3.5 What already works cross-instance — the confusing half-working state

The ledger names presence. It is right, and the list is longer:

| Mechanism | Backing store | Cross-instance today? |
|---|---|---|
| Presence dots — `markOnline` / `markOffline` (`AppNotificationWebSocketHandler.kt:84, 98, 117` → `DeviceSessionServiceImpl:352, 358`) | Redis sets | **yes** |
| Device sessions / refresh-token rotation (`DeviceSessionServiceImpl`) | Redis buckets | **yes** |
| ML job queue (`RedissonMlTaskQueue`) | Redis blocking queue | **yes** |
| Field tracking geo (`FieldTrackingServiceImpl`) | Redis geo | **yes** |
| Tenant-scoped dashboard cache (commit `d1cb996`, `ReactiveRedisCache`) | Redis | **yes** |
| Notification inbox rows | Postgres | **yes** |
| **Realtime WebSocket push** | **in-JVM `Sinks.Many`** | **no** |

Every stateful thing this feature touches is already shared except the one hop that delivers it. On
two replicas an operator would see a user's presence dot lit from replica A while replica B is the
one that has their socket and is not sending them anything. That is a genuinely nasty debugging
experience and is the ledger's best argument, which I endorse without qualification.

### 3.6 Costing the Redisson `RTopic` option

Redisson is already a dependency (`build.gradle.kts:76`,
`org.redisson:redisson-spring-boot-starter:4.6.1`) and `RedissonClient` is already injected in four
places. `grep` finds **no existing `getTopic` / `RTopic` use anywhere in the repo**, so this would be
the first pub/sub usage — new API surface, but not a new dependency, broker, process or datastore.

Shape, once the per-session registry from §1.4 exists:

```kotlin
// publish side: broadcastStatus() publishes instead of iterating locally
topic.publish(payload)
// subscribe side: one listener per JVM, at startup, feeding the local registry
topic.addListener(NotificationPayload::class.java) { _, payload -> fanOutLocally(payload) }
```

Concrete cost:

- ~20 lines plus a `TypedJsonJacksonCodec` (the exact pattern `RedissonMlTaskQueue.kt:8` and
  `DeviceSessionServiceImpl.kt:13` already use — codec choice is a solved problem here).
- One extra Redis connection per JVM for the subscription. Redisson's listener callback runs on a
  `redisson-netty-*` thread, so the local fan-out must not block — which the registry version does
  not, since `tryEmitNext` is non-blocking. (`DeviceSessionServiceImpl.kt:71–76` documents this same
  hazard from the other direction.)
- **Durability: not required, and that is the point.** Production Redis is RDB-only. Redis pub/sub
  is fire-and-forget by design, so it introduces no durability expectation to disappoint. A message
  dropped because a replica was mid-restart is exactly the case the inbox row already covers. This
  satisfies the standing constraint rather than straining it.
- Do it *after* the per-session registry, not instead of it. Publishing into a broken local sink
  would just distribute Finding B across replicas.

---

## 4. What to build, in order

### Rank 1 — Replace the shared sink with a per-session registry

- **Problem:** Findings A and B. Realtime delivery permanently dies after the first full
  disconnect, and one stalled tab can silence every other user. Both silent.
- **Size:** ~40 lines in one file plus one test. `ConcurrentHashMap<String, Conn>`, `put` at
  `:78`, `remove` in the existing `doFinally` at `:114`, `broadcastStatus` iterates values, each
  session gets `Sinks.many().unicast().onBackpressureBuffer()`.
- **Test:** a JVM-level test that emits, subscribes, disconnects, subscribes again, emits, and
  asserts the second subscriber receives it. That single test fails today.
- **Trigger:** none needed. **This is the one thing here that is a bug rather than a design
  preference.** Everything else in this document is optional; this is not.
- **Deploy coupling:** none. Wire format unchanged, no frontend change.

### Rank 2 — Give the two unrestricted producers an audience

- **Problem:** §2.2. `PredictionEventListener.kt:118–126` broadcasts a complete `PythonMlResponse`
  for one farm to every authenticated socket in the tenant, including 20 active `FARMER` accounts.
- **Size:** one argument at one call site (`audienceRoles = listOf("ADMIN", "SUPER_ADMIN", "OWNER",
  "EXTENSION_WORKER")`, matching `:219`). Optionally drop `result` entirely, since the frontend
  ignores it (§2.3).
- **`HIGH_RISK_FARMER_DETECTED` (`:163–174`) is a separate, product decision**, because the inbox
  makes the same choice deliberately (`HighRiskFarmerDetected.kt:32`). Changing the socket without
  changing the inbox would make the two disagree. Ask before touching it; do not "fix" it in the
  same commit as Rank 1.
- **Trigger:** the `PredictionCompleted` half is worth doing now — it is one argument and it closes
  a real over-share. The `HighRiskFarmerDetected` half is triggered by a decision that farmers do
  (or do not) get dashboard accounts.
- **Deploy coupling:** none. Restricting an audience can only reduce what a client receives, and the
  frontend does not listen for `completed` inbox-side anyway (`NotificationPopover.tsx:66`).

### Rank 3 — Do nothing about cross-replica fan-out. Write the trigger down.

- **Problem it solves:** none that exists. The multi-replica failure mode is genuinely unreachable:
  one nginx upstream line, one compose service, `container_name: agri-app` structurally blocking
  `--scale`, and 3.9 GB of RAM already shared four ways.
- **Recommendation:** **do not build it.** The ~20-line `RTopic` estimate in §3.6 is sound and will
  still be sound later; the design does not decay. Building it now costs a first-ever pub/sub
  integration, a codec, a connection and a thread-safety argument, to fix a topology nobody can
  reach without a deliberate three-file change.
- **Trigger, stated precisely enough to be actionable — any one of:**
  1. a second `server` line in `nginx/default.conf.template`'s `app_upstream`;
  2. removal of `container_name: agri-app` from `docker-compose.prod.yml` (the necessary
     precondition for `deploy.replicas` or `--scale`);
  3. a second host or a move off single-VM compose;
  4. a realtime-latency complaint that survives Rank 1 — i.e. one where the socket is provably alive
     and the message still did not arrive.
- **When the trigger fires, do it in the same change as nothing else.** Presence, sessions, the ML
  queue, the cache and the inbox are already cross-instance (§3.5); realtime is the only gap, and
  half-fixing it produces the "her dot is green but she gets no notifications" state that is far
  more expensive to diagnose than to prevent.

### Rank 4 — Do nothing about `refetchIntervalInBackground`, but correct the ledger note

- **Problem:** the ledger records a guarantee (§3.2) that the frontend does not provide. That is a
  documentation defect, not a product one — a stale badge on an unfocused tab harms nobody.
- **Size:** amend `progress.md:132–133` to say "within 60 s of the tab being focused". Zero code.
- **Do not** add `refetchIntervalInBackground: true`. It would poll `/notifications/unread-count`
  every 60 s per abandoned tab forever, on a VM that is also running Postgres — trading a
  non-problem for a real one.
- **Trigger for revisiting:** a user-visible complaint that the bell is stale *while they are
  looking at it*. That would be Finding B, not the poll.

### Explicitly not recommended

- **Sink per tenant, or per user.** §1.4. More bookkeeping, an eviction race the per-session version
  does not have, and it preserves both bugs at finer granularity. The predicate saving it buys is
  measured against ~105 evaluations/second at an unreachable peak.
- **Splitting `RealtimeNotificationPublisher` into `broadcastStatus` + `publishToUser`** as §5 of the
  design spec proposes. `SessionCtx` (`:137`) already carries `userId`; once the registry from
  Rank 1 exists, per-user delivery is one predicate on an existing field. Add the method when a
  producer needs it, not before — there is no such producer today.
- **Replacing `result: Any?` with a sealed hierarchy.** The frontend deliberately treats every
  message as "something changed" and refetches (`NotificationPopover.tsx:56–58`). Typing a field
  nobody reads is ceremony.

---

## Appendix: how the Reactor claims were verified

Nothing in §1.3 rests on documentation. Method:

1. Located the resolved artifact: `~/.gradle/caches/modules-2/files-2.1/io.projectreactor/
   reactor-core/3.6.8/.../reactor-core-3.6.8.jar` (the version this build resolves).
2. `javap -c` on `SinksSpecs$UnsafeSpecImpl` to read the constructor arguments
   `onBackpressureBuffer()` actually passes — `autoCancel = true`, `prefetch = 256`.
3. `javap -c` on `SinkManyEmitterProcessor` for `remove`, `add`, `subscribe`, `tryEmitNext`,
   `checkTerminated` and `isDetached`, to establish the termination path and that `tryEmitNext`
   returns `OK` on a terminated sink.
4. Compiled and ran a standalone `SinkRepro.java` against that jar plus
   `reactive-streams-1.0.4.jar` on Java 22 — no Spring, no Gradle, no project code. Output quoted
   verbatim in §1.3. Source lives in this session's scratchpad, deliberately not added to the repo.

No Gradle task was run, no file in the repository was modified, and the only database access was
`SELECT` against `agrotech`.
