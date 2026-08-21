# Activity audit enrichment

**Status:** design, awaiting review
**Date:** 2026-08-18

## The problem

"Recent Activity & Sign-in History" currently shows rows like this:

```
17/08/2026, 09:22   LOGIN   Unknown IP
17/08/2026, 08:59   POST    127.0.0.1
```

Three separate defects produce that.

`AuditLogWebFilter` records `request.method.name()` as the action, so every write is `POST`,
`PUT`, `PATCH` or `DELETE`. Nobody can answer "who approved this farmer" from that.

`ipAddress` reads `request.remoteAddress`, which is the socket peer. Every request arrives through
Vercel and then nginx, so the peer is always the local hop — hence `127.0.0.1`. `AuthController`
reads the same thing and falls back to the string `"Unknown IP"`, which is the LOGIN rows.

`userAgent` exists as a column and is never populated by the filter at all.

## Decisions taken

| Decision | Choice | Rationale |
| --- | --- | --- |
| Retention | 90 days, monthly partitions, swept | Bounded disk on a VM with 12 GB free; the pattern `worker_locations` already uses |
| Geolocation | HTTP API (ipinfo/ip-api) | Chosen over an offline MaxMind DB; constrains the design — see below |
| Read logging | Yes, views included | "Everything since they land on the system" |
| Keystroke capture | **Excluded** | See "Explicitly out of scope" |

## Storage: partition before enriching, not after

Enriching rows makes each one bigger, and adding view logging multiplies how many there are. Doing
that to an unpartitioned table on a disk with 12 GB free is how the database stops accepting
writes.

`user_activity_logs` becomes `RANGE`-partitioned on `created_at`, monthly, exactly like
`worker_locations` (V8). `FieldRetentionJob` already creates future partitions ahead of time and
drops expired ones; this table joins that job rather than gaining a second one. Dropping a
partition is instant and returns the disk; a `DELETE` over millions of rows would hold locks and
leave bloat that this VM has no headroom to `VACUUM FULL`.

Estimated steady state at 90 days: ~1.5 GB including indexes.

**Migration note.** Postgres cannot convert a populated table to partitioned in place. The
migration creates `user_activity_logs_partitioned`, copies existing rows into it, then swaps names
inside one transaction. Existing rows are few enough for this to be quick; if that stops being
true, the copy moves to a backfill job and the swap happens after.

## Schema

Existing columns are kept. `details` (jsonb) already exists and absorbs most enrichment without new
columns; anything that needs filtering or indexing gets a real column instead.

```
-- new columns
action_type        text        -- CREATE | UPDATE | DELETE | VIEW | APPROVE | REJECT | LOGIN | ...
entity_type        text        -- farmer | intervention | user | role | ...
entity_label       text        -- "Musa Ibrahim" — what the row means to a human, denormalised
                               -- on purpose: the farmer may be deleted later and the audit row
                               -- must still read as evidence
changes            jsonb       -- { "status": { "from": "PENDING", "to": "APPROVED" } }
geo_country        text
geo_region         text
geo_city           text
device_type        text        -- mobile | tablet | desktop | bot
os_name            text
browser_name       text

-- existing, now actually populated
ip_address         text        -- the real client IP (see below)
user_agent         text        -- raw UA string, kept alongside the parsed fields
```

`entity_label` is deliberate denormalisation. An audit row that says "approved farmer
`7830aa3f-…`" is useless once that farmer is deleted, and a join that resolves it is a join that
returns nothing.

## The real client IP

This is a prerequisite, not a nice-to-have: geolocation of `127.0.0.1` is worthless, and
`RateLimitingWebFilter` keys its per-IP auth budget on the same broken value — so login, register
and refresh currently share **one bucket for the whole platform**. Ten attempts by anybody locks
out everybody.

The chain is browser → Vercel → nginx → app. nginx already sets `X-Forwarded-For`
(`$proxy_add_x_forwarded_for`), so the header arrives; `forward-headers-strategy: framework` does
**not** populate `remoteAddress` from it, which is why prod still logs the local hop.

Reading the leftmost `X-Forwarded-For` entry is the usual fix and is **not sufficient here**. The
Next.js proxy forwards client headers wholesale, so a caller can prepend any value: the audit trail
would contain attacker-supplied addresses, and the rate limiter could be bypassed by rotating a
fake IP per request.

So:

1. **`agri-ews`** — `/api/proxy` strips inbound `x-forwarded-for` and `x-real-ip` and re-sets them
   from Vercel's own value, which Vercel derives from the TCP peer and a client cannot forge.
2. **backend** — one `ClientIpResolver` in `core`, used by all three call sites
   (`AuditLogWebFilter`, `AuthController`, `RateLimitingWebFilter`), preferring the trusted header
   and falling back to `remoteAddress`.

One resolver, not three readings of the same header, because the rate limiter and the audit trail
disagreeing about who the caller is would be its own class of bug.

## Capture: domain actions, not HTTP verbs

Two layers, because neither alone covers it.

**Layer 1 — the filter, enriched.** `AuditLogWebFilter` keeps recording every mutating request, but
derives `action_type` and `entity_type` from the route rather than the verb
(`PATCH /farmers/{id}/review` → `APPROVE`/`REJECT` on `farmer`). This guarantees a row exists for
every mutation even when nobody remembered to annotate anything. It cannot know `entity_label` or
`changes`.

**Layer 2 — explicit records at the point of change.** Services that mutate a domain object record
the label and the before/after diff, because that is the only place both are known.
`InterventionServiceImpl.saveAndEvict` is the shape to copy: one place all mutations already funnel
through.

The two layers are reconciled by the filter skipping a request whose handler already recorded one,
via a marker on the exchange attributes. Without that, every reviewed farmer produces two rows.

`changes` is computed by comparing the loaded entity to the saved one, the same diff
`UserRepositoryAdapter.saveChanged` already performs to build its `UPDATE` — that logic is reused
rather than reimplemented.

## Views

`GET` requests are recorded with `action_type = VIEW`, subject to two rules:

- **Only entity reads.** `GET /farmers/{id}` is recorded; `GET /admin-dashboard/stats` is not.
  Recording every list and widget poll would bury the rows that matter under refresh noise.
- **Deduplicated per user/entity/minute.** A dashboard that polls, or a reviewer clicking between
  tabs, otherwise writes dozens of identical rows a minute.

## Geolocation

An HTTP API was chosen, which forces the pipeline shape:

- **Never on the request path.** The audit row is written first, without geo. Enrichment happens
  after, so a slow or down provider cannot add latency to a user's request.
- **Cached by IP**, long TTL, through the existing `CacheService`. Unique IPs per tenant are few,
  so the hit rate is high and the provider sees roughly one call per new address rather than one
  per request.
- **Circuit-broken**, via the resilience4j instance pattern already in `application.yml`. Note the
  open bug in `ExternalWeatherApiClientImpl`: annotation `fallbackMethod` cannot resolve on a
  suspend function, so this client uses the programmatic `executeSuspendFunction` form instead.
- **Fails soft.** No geo means `geo_* = null` and the row still records IP, action and actor. A
  geolocation outage must never cost an audit entry.

**Privacy note.** Every client IP is sent to a third party. Under NDPR that is a processor
relationship and belongs in the privacy policy. This is the direct consequence of choosing an API
over the offline database, and is recorded here so the tradeoff is visible rather than implicit.

## User agent

Parsed into `device_type`, `os_name`, `browser_name`; the raw string is kept alongside, because
parsers go stale and the original is the evidence.

Parsing is a small dependency (`uap-java`) or ~40 lines of pattern matching. Recommendation: the
patterns, given the field is descriptive rather than load-bearing and a dependency that ships a
regex database is a poor trade for it.

## Redaction

Audit rows must never become the place sensitive data leaks from.

- **Never recorded:** password fields, token values, `Authorization` headers.
- **Masked:** NIN and phone in `changes` (`"NIN": {"from": "***4321", "to": "***9876"}`), so a
  change is visible without the value being republished.
- Request bodies are **not** stored wholesale. Only the computed diff of known fields is, which
  bounds both size and exposure.

## Explicitly out of scope

**Keystroke capture**, which was requested and is not being built.

It would record passwords as they are typed, the free-text rejection reasons admins write about
named farmers, and NIN digits mid-entry — data this system otherwise deliberately never stores. It
is also a poor audit trail: incidents are reconstructed from "who did what to which record", not
from a character stream, and the volume would dwarf everything above.

Every question a keystroke log is imagined to answer — who changed this, when, from where, from
what value to what value — is answered by `changes`, `entity_label`, `ip_address` and `geo_*`
above, without holding a copy of everything anyone has ever typed.

If there is a specific requirement behind the request (proving a specific admin edited a specific
field, say), it should be named — it is very likely already covered.

## Failure modes

| Failure | Behaviour |
| --- | --- |
| Geolocation provider down / rate-limited | Row written, `geo_* = null`, breaker opens |
| Audit write fails | Logged and swallowed — never breaks the user's request (unchanged) |
| No trusted IP header | Falls back to `remoteAddress`; row still written |
| Partition missing for the current month | `FieldRetentionJob` pre-creates three months ahead; an insert with no partition is an **error**, so this is the one thing that must not drift |

## Verification

- Partition creation and the 90-day drop: assert against a seeded table, mirroring the existing
  retention tests.
- `ClientIpResolver`: table-driven over spoofed, chained and absent headers — including the
  spoofing case, which is the reason the trusted header exists.
- Redaction: assert password and token fields never appear in a recorded row.
- Rate limiting: two callers behind the same proxy must get **separate** buckets. This is the
  regression test for the bug this work fixes.
- End to end: approve a farmer, assert one row with `action_type = APPROVE`, the correct
  `entity_label`, and `changes.status = {from: PENDING, to: APPROVED}` — and exactly one, not two.

## Resolved

**Unauthenticated visits are not recorded.** Logging starts at login. The existing rule stands —
no row without a tenant read from a signed token — so an outsider still cannot write into an
organisation's audit trail, and a login page viewed by someone who never signs in leaves no row.

**Provider.** ip-api.com was chosen for being free and needing no token. Its free tier is licensed
for non-commercial use only, which does not fit a commercial platform, so it is recorded here as a
stopgap rather than the answer.

The volume reframes that choice. Because lookups are cached per address, call volume tracks
**unique IPs, not requests** — fifty staff on office and mobile connections produce tens to low
hundreds of distinct addresses a month, not tens of thousands. Any free tier is therefore
sufficient, and the deciding factor is licence terms rather than quota.

So the provider is a swappable detail: it sits behind one adapter with the endpoint and token in
configuration. Verify current terms before committing to any of these, as they change:

| Option | Shape | Note |
| --- | --- | --- |
| **ipinfo.io** | free tier, token | Commercial use permitted on the free plan — the recommendation |
| MaxMind GeoLite2 | offline file, no calls at all | Free with attribution; no IP leaves the VM. Originally chosen, then changed |
| ipwho.is / freeipapi.com | free, no token | Commercial-friendly, smaller operations — usable fallback, thinner guarantees |
| ip-api.com | free, no token | **Non-commercial licence.** Current choice, to be replaced |

Starting on ip-api.com and swapping later costs one class and no data migration: geolocation is
derived, so re-resolution can backfill rows written while a provider was unavailable or wrong.
