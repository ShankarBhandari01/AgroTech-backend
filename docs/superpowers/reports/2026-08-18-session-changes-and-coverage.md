# Changes and coverage — review report

**Date:** 2026-08-18
**Nothing in this report has been pushed. Nothing on the current branch has been committed.**

Read this alongside the two documents it refers to:
- Design: `docs/superpowers/specs/2026-08-18-activity-audit-enrichment-design.md`
- Plan: `docs/superpowers/plans/2026-08-18-activity-audit-storage-foundation.md`

---

## 1. Uncommitted — `feat/audit-storage-foundation` (backend)

This is the work in progress. Everything below sits in the working tree.

| File | Lines | What it is |
| --- | ---: | --- |
| `db/migration/V42__activity_log_enrichment_columns.sql` | 32 | New nullable columns, unpopulated |
| `db/migration/V43__activity_log_partitioning.sql` | 133 | Converts the table to monthly partitions |
| `test/.../migration/MigrationTestSupport.kt` | 120 | Applies migrations to a copy of the production schema |
| `test/.../migration/ActivityLogSchemaTest.kt` | 211 | 8 tests asserting the resulting shape |
| `test/resources/db/baseline_schema.sql` | 2494 | Production schema, structure only, no rows |
| `audit/data/entity/UserActivityLogEntity.kt` | +33 | Fields for the new columns, all defaulting to null |
| `build.gradle.kts` | +4 | JDBC driver at test scope |

**Behaviour is unchanged.** The activity log still records an HTTP verb, still leaves `user_agent`
empty, and every new column is null. That is the point of shipping storage separately — the capture
work becomes a code change rather than a code change plus a table rewrite.

### Open findings on this work

Four reviewers examined V43 independently. Requirements compliance and migration correctness came
back with no critical findings; row preservation, transactional safety and partition boundaries were
each verified. Three findings are being fixed now, one is parked:

| Severity | Finding | State |
| --- | --- | --- |
| Important | Table ownership is never transferred to `agri_app`, so the retention job cannot create partitions. Fails invisibly until the pre-created months run out | fix in progress |
| Important | The policy's `WITH CHECK` half has no behavioural coverage — `WITH CHECK (true)` fails no test | fix in progress |
| Minor | A comment claims "15 null rows" carried forward from V37; production has 0 | fix in progress |
| Minor | Table comments and the per-partition RLS loop were not in the brief | **parked** — both mirror the existing convention for the same table (V25, V36); removing them would weaken defence in depth for no gain |

### Not yet built

**Task 4, the retention sweep, is not written.** V43 pre-creates three months of partitions and
nothing renews them. An `INSERT` with no matching partition is an error, not a degradation, so if
Task 4 does not ship, audit writes begin failing roughly three months after V43 deploys. The brief
is written and ready.

---

## 2. Committed but unpushed

| Repo | Branch | What |
| --- | --- | --- |
| backend | `fix/real-client-ip` | Real client address for the audit log, sign-in history and the rate limiter |
| backend | `docs/activity-audit-enrichment` | The design document |
| frontend | `fix/forward-real-client-ip` | The proxy half of the same fix |

The two IP branches are one change and must land together. Apart, the backend trusts a header the
caller can still set.

## 3. Already released

| Repo | Version | Contents |
| --- | --- | --- |
| backend | **v1.1.0** | Cross-instance realtime, cache-aside rollout, config cleanup, the abandoned-shift sweep fix, TLS and deploy fixes |
| frontend | **v1.0.1** | Farm photo uploads (the 4.5 MB Vercel limit), the address-check CSP fix |

Frontend `fix/admin-reviews-crash` is pushed but unmerged.

---

## 4. Coverage

Whole app module, verified from the JUnit XML rather than the build's exit status:

```
tests=216   failures=0   skipped=0
```

`skipped=0` is checked explicitly on every run. `MigrationTestSupport` skips via JUnit assumptions
when no database is reachable, and a fully skipped suite still reports BUILD SUCCESSFUL — so a green
build is not by itself evidence that anything ran.

Suites added or extended across this session:

| Suite | Tests | What it protects |
| --- | ---: | --- |
| `ActivityLogSchemaTest` | 8 | Partitioning, RLS, foreign keys, partition routing, cross-tenant isolation |
| `InterventionServiceTest` | 19 | Includes 5 new: cache eviction on every write path, and none on a refused write |
| `Resilience4jConfigResolutionTest` | 4 | That deleting 80 lines of config did not silently revert every breaker to library defaults |
| `HttpConnectionPoolConfigTest` | 3 | That the outbound pool size is real rather than decorative |
| `ReferenceDataCacheEvictionTest` | 3 | That adding a module also invalidates the permission list |
| `ClientIpResolverTest` | 11 | Spoofed, chained and absent headers; two callers behind one proxy get separate buckets |

Frontend: `npm test` 46/46, `tsc --noEmit` clean, `eslint` 0 errors, `next build` succeeds.
`tests/jpeg-exif.test.mts` adds 10 covering the EXIF splice that keeps a resized farm photo locatable.

### What the coverage does not cover

Stated plainly, because a coverage table invites the opposite assumption:

- **The canvas resize itself.** The byte-level EXIF splice is tested; the browser image path is not,
  because it needs a DOM and this repository has no such harness. One manual upload of a large photo
  from a real phone is worth doing before trusting it.
- **The migrations against production data.** They are tested against a copy of the production
  *schema* with no rows. The 146 live rows have not been through this.
- **Anything requiring a database in CI.** These tests skip silently without one.

---

## 5. Things found along the way that are not mine to fix

Each of these is independent of the work above and was surfaced while doing it.

1. **The repository cannot create a database from nothing.** There is no `V1__`; the base schema came
   from Nest/Drizzle before the Kotlin cutover. Flyway against an empty database fails on V3 with
   `relation "users" does not exist`. A new developer must be handed a dump.
2. **Nothing backs that database up.** `docs/RUNBOOK.md:284` — "pg_dump is not automated." The schema
   exists in one VM's data directory. The fixture added here is a structure-only snapshot, not a
   backup.
3. **`worker_locations` partitions may have no row-level security in production.** `FieldRetentionJob`
   creates them with no `ENABLE ROW LEVEL SECURITY`, and GRANTs propagate from parent to partition —
   so a query naming a partition directly could read across tenants. Pre-existing; worth checking.
4. **The Resilience4j suspend-fallback bug is still open** — `fallbackMethod` cannot resolve on a
   suspend function, at three call sites. `getCropHealth` has no other degradation path.
5. **The 8 MB server-side photo limit is now unreachable** through the web app, since Vercel refuses
   at 4.5 MB first.
