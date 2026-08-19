# Activity Audit — Capture (Plan B) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax.

**Goal:** Make the activity log say what happened, to which record, and what changed — instead of an HTTP verb.

**Architecture:** Two capture layers. The existing `AuditLogWebFilter` keeps guaranteeing a row for every mutating request and derives a domain action from the route. Services that mutate a record additionally supply the human label and the before/after diff, because that is the only place both are known. A marker on the exchange reconciles them so one action never produces two rows.

**Tech Stack:** Kotlin, Spring WebFlux, Spring Data R2DBC, JUnit 5, MockK, AssertJ.

**Spec:** `docs/superpowers/specs/2026-08-18-activity-audit-enrichment-design.md`
**Depends on:** Plan A (`docs/superpowers/plans/2026-08-18-activity-audit-storage-foundation.md`) — V42's columns and V43's partitioning must be in place. They are, uncommitted, on `feat/audit-storage-foundation`.

## Global Constraints

- **Audit writes are fire-and-forget.** Nothing here may add latency to, or fail, a user's request. The existing filter subscribes independently; keep that property.
- **No row without a tenant from a signed token.** Unauthenticated visits are not recorded (spec, "Resolved"). Do not reintroduce the `X-Tenant` fallback — an audit trail an outsider can write to is not evidence.
- **Never record:** password fields, token values, `Authorization` headers. **Mask** NIN and phone inside `changes`.
- **Never store a request body wholesale** — only the computed diff of known fields, which bounds size and exposure.
- Row size drives disk on a VM with ~12 GB free. `entity_label` is capped at 200 chars, `changes` holds only changed fields.
- Existing behaviour must not regress: 225 app tests currently pass, 0 skipped.

---

## File Structure

| File | Responsibility |
| --- | --- |
| `audit/dto/request/CreateAuditLogRequest.kt` | Carries the new fields inward |
| `audit/domain/model/UserActivityLog.kt` | Domain shape |
| `audit/data/repository/AuditLogRepositoryAdapter.kt` | Maps domain ↔ entity, including `changes` as jsonb |
| `audit/domain/usecase/AuditLogServiceImpl.kt` | Passes fields through |
| `audit/controller/AuditLogWebFilter.kt` | Layer 1: route → action/entity, user agent, skip-if-already-recorded |
| `audit/domain/ActionClassifier.kt` (new) | Pure route+method → action type + entity type |
| `audit/domain/UserAgentParser.kt` (new) | Pure UA string → device / os / browser |
| `audit/domain/AuditRedaction.kt` (new) | Pure field masking |
| `audit/domain/AuditRecorder.kt` (new) | Layer 2: what services call to record a labelled, diffed change |
| `audit/dto/response/AuditLogResponse.kt` | Surface the new fields to the UI |

**Deliberately NOT in this plan:** geolocation (Plan C), and the frontend redesign of the activity card. Both depend on this landing first.

---

### Task 1: Carry the fields through the write path

Nothing new is captured yet — this makes it *possible* to capture, so later tasks are one-line additions rather than plumbing.

**Files:** `CreateAuditLogRequest.kt`, `UserActivityLog.kt`, `AuditLogRepositoryAdapter.kt`, `AuditLogServiceImpl.kt`, `AuditLogResponse.kt`
**Test:** `app/src/test/kotlin/com/farmerxential/agri/audit/AuditLogMappingTest.kt` (new)

**Requirements**

1. Add to the request DTO, the domain model, and the mapping in both directions: `actionType`, `entityType`, `entityLabel`, `changes`, `deviceType`, `osName`, `browserName`, and `userAgent` (which already exists on the entity and domain model but is never populated — wire it end to end).
2. `changes` is a JSON string in the domain and DTO; the R2DBC `Json` wrapper stays in the data layer, matching how `details` is already handled. Follow that exactly.
3. Every new field is nullable with a null default, so no existing construction site changes.
4. `AuditLogResponse` gains the same fields — the UI cannot show what the API does not return.

**Tests:** a domain→entity→domain round trip preserving every new field, including `changes` as valid JSON; and null-in, null-out. Assert against the real mapping functions, not a mock.

**Verify:** `test` passes; nothing else changes behaviour.

---

### Task 2: Derive the action, and record the user agent

**Files:** `ActionClassifier.kt` (new), `UserAgentParser.kt` (new), `AuditLogWebFilter.kt`
**Tests:** `ActionClassifierTest.kt`, `UserAgentParserTest.kt` (both new)

**Requirements**

1. `ActionClassifier` is a **pure function**: `(HttpMethod, resourcePath) -> Pair<actionType, entityType>`. No Spring, no I/O — so it is table-testable.
   - `POST /farmers` → `CREATE` / `farmer`; `PATCH /farmers/{id}` → `UPDATE` / `farmer`; `DELETE` → `DELETE`.
   - Route-specific verbs win over the method: `PATCH /admin-dashboard/farmers/{id}/review` is `APPROVE` or `REJECT`, not `UPDATE`. The status is in the body, which the filter cannot see — so the classifier returns `REVIEW` and Layer 2 refines it. Do not guess from the body.
   - Unknown routes fall back to the method name, so a new endpoint degrades to today's behaviour rather than losing its row.
2. `UserAgentParser` is pure: UA string → `deviceType` (mobile/tablet/desktop/bot/unknown), `osName`, `browserName`. **Pattern matching, no new dependency** — a regex database is a poor trade for a descriptive field. Keep the raw string alongside; parsers go stale and the original is the evidence.
3. The filter populates `actionType`, `entityType`, `userAgent`, `deviceType`, `osName`, `browserName` on every row it already writes.

**Tests:** table-driven. For the classifier, one case per route family including the review route and an unknown route. For the parser, real UA strings — a current Chrome on Android, Safari on iOS, a desktop Firefox, a bot, an empty string, and a garbage string. Assert the fallbacks explicitly; a parser that silently returns "unknown" for a common browser is the failure that matters.

**Verify:** the filter's existing rows keep being written; run the suite.

---

### Task 3: Point-of-change records — label, diff, redaction, no duplicates

**Files:** `AuditRecorder.kt` (new), `AuditRedaction.kt` (new), `AuditLogWebFilter.kt`, `InterventionServiceImpl.kt`, the farmer-review use case
**Tests:** `AuditRedactionTest.kt`, `AuditRecorderTest.kt` (new)

**Requirements**

1. `AuditRedaction` is pure and **deny-by-default for sensitive names**: any field whose name matches password/token/secret/authorization is dropped entirely; NIN and phone are masked to their last four characters. Everything else passes. Test the negative case hardest — a field named `passwordHash` must not appear in output under any casing.
2. `AuditRecorder` records a change with `entityType`, `entityLabel` and a diff, and **marks the exchange** so `AuditLogWebFilter` skips that request. Without the marker, a reviewed farmer produces two rows.
3. The diff compares loaded vs saved and includes **only changed fields**, shaped `{"status": {"from": "PENDING", "to": "APPROVED"}}`.

   **Correction to an earlier draft of this plan, which said to reuse `UserRepositoryAdapter.saveChanged`. Do not.** Two reasons, and the second is a security defect:

   - Its `MUTABLE_COLUMNS` is `Map<String, (User) -> Any?>` — typed to `User`, so it cannot diff an intervention or a farmer anyway.
   - **It includes `passwordHash`.** Reusing that map as an audit diff source would write password hashes into the audit trail, and it would look like careful reuse while doing it.

   Write a small generic helper instead: given a map of field name to accessor supplied *by the caller*, return only the entries whose values differ. Redaction (Requirement 1) is applied **inside** that helper, so a sensitive field cannot reach a row by a caller forgetting to filter it. Deny-by-default, not remember-to-exclude — the audit path is exactly where "someone will remember" fails.

   Add a test asserting that a field named `passwordHash` present in a caller-supplied map never appears in the output. That test is the guard against this mistake being made again.
4. Wire two call sites, chosen because they are the ones that motivated this work:
   - `InterventionServiceImpl.saveAndEvict` — every intervention mutation already funnels through it.
   - The farmer review path — `APPROVE`/`REJECT` with the farmer's name as `entity_label`, which is the row a human actually wants to read.
5. `entity_label` is captured **at the time of the action** and never resolved by join later. Truncate to 200 chars.

**Tests:** redaction (including casing variants and a nested field); a diff containing only changed fields; and — the one that matters — that a request handled by `AuditRecorder` produces exactly **one** row, not two. Assert the marker's effect on the filter, not merely that the marker is set.

---

### Task 4: View logging

**Files:** `AuditLogWebFilter.kt`, `ViewLogPolicy.kt` (new)
**Tests:** `ViewLogPolicyTest.kt` (new)

**Requirements**

1. Record `GET` requests as `action_type = VIEW`, but **only entity reads**: `GET /farmers/{id}` yes, `GET /admin-dashboard/stats` no. A list or dashboard widget poll must not be recorded, or the rows that matter drown in refresh noise. `ViewLogPolicy` is a pure predicate over the resource path — table-testable.
2. **Deduplicate per user + entity + minute.** A reviewer clicking between tabs, or a polling dashboard, must not write dozens of identical rows a minute.

   **Correction to an earlier draft, which said to use `CacheService`. It cannot express this.** That interface is `getOrLoad` / `evict` / `clear`: `getOrLoad` returns a value but never reveals whether it was a hit or a miss, and "was this the first view in the window" is exactly a hit-or-miss question.

   Use Redisson's reactive bucket instead — `trySet(value, ttl)` returns true only when the key was absent, which is the semantic required, atomically and across instances. This is not new infrastructure: `RateLimitingWebFilter` already holds `redissonClient.reactive()` and keys per-caller state the same way. Follow its shape.

   The key must include the user id, so one reviewer's view does not suppress another's, and the entity id, so viewing a different record is never suppressed.
3. Views are still subject to the tenant rule: no token, no row.

**Tests:** the policy admits an entity read and rejects a collection/dashboard path; the deduper suppresses a second identical view inside the window and admits one outside it, and admits a different entity inside the same window.

**Verify:** full suite; then confirm by hand against a running app that opening one farmer profile writes one row, and refreshing it immediately writes none.

---

## Verification

```bash
docker compose up -d postgres
java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain test
```

Confirm from the JUnit XML, not the exit status — `MigrationTestSupport` skips when no database is reachable and a skipped suite still reports BUILD SUCCESSFUL:

```bash
python3 -c "
import glob, xml.etree.ElementTree as ET
t=f=s=0
for x in glob.glob('*/build/test-results/test/TEST-*.xml'):
    r=ET.parse(x).getroot(); t+=int(r.get('tests')); f+=int(r.get('failures'))+int(r.get('errors')); s+=int(r.get('skipped'))
print('tests=%d failures=%d skipped=%d'%(t,f,s))"
```

**End-to-end check that no unit test can give:** with the app running, approve a farmer, then read the row back:

```sql
SELECT action_type, entity_type, entity_label, changes, device_type, browser_name, ip_address
  FROM user_activity_logs ORDER BY created_at DESC LIMIT 1;
```

Expect `APPROVE` / `farmer` / the farmer's name / `{"status":{"from":"PENDING","to":"APPROVED"}}` — and exactly **one** row for that action, not two.

## What this plan does NOT do

Geolocation (Plan C) and the frontend activity-card redesign. After this lands, `geo_*` remain null and the UI still shows one line per row — but the line finally says something.
